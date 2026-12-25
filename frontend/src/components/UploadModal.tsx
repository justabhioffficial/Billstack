import React, { useState, useEffect, useRef } from 'react';
import { X, Upload, Camera, AlertTriangle, FileText, RotateCw, RefreshCw, WifiOff } from 'lucide-react';
import { api } from '../services/api';
import { ApiResponse, Receipt } from '../types';
import { useNavigate } from 'react-router-dom';

interface UploadModalProps {
  isOpen: boolean;
  onClose: () => void;
  onSuccess?: () => void;
}

const ALLOWED_TYPES = ['image/jpeg', 'image/png', 'image/jpg', 'image/webp', 'application/pdf'];
const MAX_SIZE_BYTES = 10 * 1024 * 1024;

export const UploadModal: React.FC<UploadModalProps> = ({ isOpen, onClose, onSuccess }) => {
  const [file, setFile] = useState<File | null>(null);
  const [previewUrl, setPreviewUrl] = useState<string | null>(null);
  const [rotation, setRotation] = useState(0);
  const [isUploading, setIsUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [error, setError] = useState<string | null>(null);
  const [isOffline, setIsOffline] = useState(() => (typeof navigator !== 'undefined' ? !navigator.onLine : false));
  const submittingRef = useRef(false);
  const navigate = useNavigate();

  useEffect(() => {
    const goOnline = () => setIsOffline(false);
    const goOffline = () => setIsOffline(true);
    window.addEventListener('online', goOnline);
    window.addEventListener('offline', goOffline);
    return () => {
      window.removeEventListener('online', goOnline);
      window.removeEventListener('offline', goOffline);
    };
  }, []);

  useEffect(() => {
    if (!file || file.type === 'application/pdf') {
      setPreviewUrl(null);
      return;
    }
    const url = URL.createObjectURL(file);
    setPreviewUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  if (!isOpen) return null;

  const validateAndSetFile = (selected: File) => {
    if (selected.size > MAX_SIZE_BYTES) {
      setError('File size exceeds the 10 MB limit.');
      return;
    }
    if (selected.type && !ALLOWED_TYPES.includes(selected.type.toLowerCase())) {
      setError('Unsupported file type. Please choose a JPG, PNG, or PDF.');
      return;
    }
    setFile(selected);
    setRotation(0);
    setUploadProgress(0);
    setError(null);
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files[0]) {
      validateAndSetFile(e.target.files[0]);
    }
    e.target.value = '';
  };

  const handleDrop = (e: React.DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      validateAndSetFile(e.dataTransfer.files[0]);
    }
  };

  /**
   * Rotates the image on a canvas ONLY if the user explicitly rotated it.
   * Uses high-quality PNG/JPEG (0.95) to preserve OCR legibility.
   */
  const maybeRotateImage = async (source: File, deg: number): Promise<File> => {
    if (deg % 360 === 0 || !source.type.startsWith('image/')) return source;
    return new Promise((resolve) => {
      const img = new Image();
      const url = URL.createObjectURL(source);
      img.onload = () => {
        const swap = deg % 180 !== 0;
        const canvas = document.createElement('canvas');
        canvas.width = swap ? img.naturalHeight : img.naturalWidth;
        canvas.height = swap ? img.naturalWidth : img.naturalHeight;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          URL.revokeObjectURL(url);
          resolve(source);
          return;
        }
        ctx.translate(canvas.width / 2, canvas.height / 2);
        ctx.rotate((deg * Math.PI) / 180);
        ctx.drawImage(img, -img.naturalWidth / 2, -img.naturalHeight / 2);
        URL.revokeObjectURL(url);
        const outType = source.type === 'image/png' ? 'image/png' : 'image/jpeg';
        canvas.toBlob(
          (blob) => {
            if (!blob) resolve(source);
            else resolve(new File([blob], source.name, { type: outType }));
          },
          outType,
          0.95
        );
      };
      img.onerror = () => {
        URL.revokeObjectURL(url);
        resolve(source);
      };
      img.src = url;
    });
  };

  const handleUpload = async () => {
    if (!file || submittingRef.current) return;
    if (!navigator.onLine) {
      setError('You are offline. Reconnect to the internet and tap Retry to upload safely.');
      return;
    }

    submittingRef.current = true;
    setIsUploading(true);
    setUploadProgress(5);
    setError(null);

    try {
      const finalFile = await maybeRotateImage(file, rotation);
      const formData = new FormData();
      formData.append('file', finalFile);
      formData.append('source', window.innerWidth < 768 ? 'MOBILE' : 'WEB');

      const res = await api.post<ApiResponse<Receipt>>('/receipts', formData, {
        headers: { 'Content-Type': 'multipart/form-data' },
        timeout: 60000,
        onUploadProgress: (evt) => {
          if (evt.total) {
            setUploadProgress(Math.min(95, Math.round((evt.loaded / evt.total) * 100)));
          }
        },
      });

      if (res.data.success) {
        setUploadProgress(100);
        setFile(null);
        setRotation(0);
        setIsUploading(false);
        submittingRef.current = false;
        onClose();
        if (onSuccess) onSuccess();
        navigate(`/receipts/${res.data.data.id}`);
      } else {
        throw new Error(res.data.message || 'Upload failed.');
      }
    } catch (err: any) {
      setIsUploading(false);
      submittingRef.current = false;
      setUploadProgress(0);
      if (err?.code === 'ECONNABORTED') {
        setError('Upload timed out. Check your connection and try again — your file is still selected.');
      } else if (!err?.response) {
        setError('Network error. Your file is still selected — reconnect and tap Retry.');
      } else {
        setError(err.response?.data?.message || err.message || 'Upload failed. Please try again.');
      }
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center p-0 sm:p-4 bg-[#0D1D2F]/60"
      role="dialog"
      aria-modal="true"
      aria-label="Upload receipt or invoice"
    >
      <div className="bg-white rounded-t-[10px] sm:rounded-[6px] max-w-lg w-full p-5 sm:p-6 border border-[#DDE3EA] max-h-[92vh] overflow-y-auto pb-[max(1.25rem,env(safe-area-inset-bottom))]">
        {/* Header */}
        <div className="flex justify-between items-center pb-3.5 border-b border-[#E8EDF2]">
          <div>
            <h3 className="text-[16px] font-semibold text-[#172B4D]">Upload receipt or invoice</h3>
            <p className="text-[12px] text-[#64748B]">JPG, PNG, or PDF up to 10 MB</p>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={isUploading}
            aria-label="Close"
            className="w-9 h-9 flex items-center justify-center text-[#64748B] hover:text-[#172B4D] rounded-[6px] hover:bg-[#F5F7FA]"
          >
            <X className="w-5 h-5" strokeWidth={1.7} />
          </button>
        </div>

        {/* Offline Banner */}
        {isOffline && (
          <div className="mt-3 p-3 bg-[#FDF6E7] border border-[#F0D9A8] text-[#7A5111] text-[12px] rounded-[6px] flex items-center gap-2">
            <WifiOff className="w-4 h-4 shrink-0" strokeWidth={1.7} />
            <span>No internet connection. Reconnect before uploading.</span>
          </div>
        )}

        {/* Error Alert */}
        {error && (
          <div className="mt-3 p-3 bg-[#FDF0EF] border border-[#F3C6C2] text-[#B42318] text-[12px] rounded-[6px] flex items-start gap-2">
            <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" strokeWidth={1.7} />
            <div className="min-w-0">
              <p className="font-medium">{error}</p>
              {error.toLowerCase().includes('limit') && (
                <button
                  type="button"
                  onClick={() => { onClose(); navigate('/billing'); }}
                  className="mt-1 font-semibold underline"
                >
                  View Pro plan
                </button>
              )}
            </div>
          </div>
        )}

        {/* Upload / Preview Zone */}
        <div className="mt-4">
          <div
            onDragOver={(e) => e.preventDefault()}
            onDrop={handleDrop}
            className={`border border-dashed rounded-[6px] p-5 text-center transition-colors ${
              file ? 'border-[#087F5B] bg-[#EEF7F4]/50' : 'border-[#CBD5E1] bg-[#F8FAFC]'
            }`}
          >
            {file ? (
              <div className="flex flex-col items-center gap-3">
                {previewUrl ? (
                  <div className="relative w-full max-h-56 bg-[#14283F] rounded-[6px] overflow-hidden flex items-center justify-center p-2">
                    <img
                      src={previewUrl}
                      alt="Selected receipt preview"
                      style={{ transform: `rotate(${rotation}deg)` }}
                      className="max-h-52 object-contain transition-transform duration-150"
                    />
                  </div>
                ) : (
                  <FileText className="w-10 h-10 text-[#087F5B]" strokeWidth={1.6} />
                )}

                <div className="min-w-0 max-w-full">
                  <div className="text-[13px] font-medium text-[#172B4D] truncate">{file.name}</div>
                  <div className="text-[11px] text-[#64748B] tabular-nums">
                    {(file.size / 1024 / 1024).toFixed(2)} MB
                  </div>
                </div>

                {!isUploading && (
                  <div className="flex items-center gap-2">
                    {previewUrl && (
                      <button
                        type="button"
                        onClick={() => setRotation((r) => (r + 90) % 360)}
                        className="min-h-[38px] px-3 bg-white border border-[#DDE3EA] text-[#172B4D] text-[12px] font-medium rounded-[6px] inline-flex items-center gap-1.5"
                      >
                        <RotateCw className="w-3.5 h-3.5" strokeWidth={1.7} />
                        Rotate
                      </button>
                    )}
                    <button
                      type="button"
                      onClick={() => { setFile(null); setRotation(0); setError(null); }}
                      className="min-h-[38px] px-3 bg-white border border-[#F3C6C2] text-[#B42318] text-[12px] font-medium rounded-[6px]"
                    >
                      Remove
                    </button>
                  </div>
                )}
              </div>
            ) : (
              <div className="flex flex-col items-center gap-3 py-3">
                <div className="w-11 h-11 bg-white rounded-[6px] border border-[#DDE3EA] flex items-center justify-center">
                  <Upload className="w-5 h-5 text-[#14283F]" strokeWidth={1.6} />
                </div>
                <div>
                  <p className="text-[14px] font-medium text-[#172B4D]">Capture or choose a receipt</p>
                  <p className="text-[12px] text-[#64748B] mt-0.5">Clear photos improve tax and total extraction</p>
                </div>
                <div className="grid grid-cols-2 gap-2.5 w-full pt-1">
                  <label className="cursor-pointer min-h-[46px] px-3 bg-[#087F5B] hover:bg-[#066649] text-white text-[13px] font-medium rounded-[6px] inline-flex items-center justify-center gap-2 transition-colors">
                    <Camera className="w-4 h-4 shrink-0" strokeWidth={1.8} />
                    <span>Scan</span>
                    <input
                      type="file"
                      accept="image/*"
                      capture="environment"
                      onChange={handleFileChange}
                      className="hidden"
                    />
                  </label>
                  <label className="cursor-pointer min-h-[46px] px-3 bg-white border border-[#087F5B] hover:bg-[#EEF7F4] text-[#087F5B] text-[13px] font-medium rounded-[6px] inline-flex items-center justify-center gap-2 transition-colors">
                    <Upload className="w-4 h-4 shrink-0" strokeWidth={1.8} />
                    <span>Gallery / PDF</span>
                    <input
                      type="file"
                      accept="image/jpeg,image/png,image/jpg,application/pdf"
                      onChange={handleFileChange}
                      className="hidden"
                    />
                  </label>
                </div>
                <p className="text-[11px] text-[#64748B]">Camera blocked? Use Gallery / PDF to pick a saved photo.</p>
              </div>
            )}
          </div>

          {/* Upload Progress */}
          {isUploading && (
            <div className="mt-3 space-y-1.5">
              <div className="flex items-center justify-between text-[12px] text-[#64748B]">
                <span>{uploadProgress < 95 ? 'Uploading receipt...' : 'Extracting financial details...'}</span>
                <span className="tabular-nums font-medium">{uploadProgress}%</span>
              </div>
              <div className="w-full h-1.5 bg-[#E8EDF2] rounded-sm overflow-hidden">
                <div
                  className="h-full bg-[#087F5B] transition-all duration-200"
                  style={{ width: `${uploadProgress}%` }}
                />
              </div>
            </div>
          )}
        </div>

        {/* Footer Actions */}
        <div className="mt-5 flex flex-col-reverse sm:flex-row justify-end gap-2 pt-4 border-t border-[#E8EDF2]">
          <button
            type="button"
            onClick={onClose}
            disabled={isUploading}
            className="min-h-[44px] sm:min-h-[38px] px-4 text-[13px] font-medium text-[#172B4D] bg-white border border-[#DDE3EA] hover:bg-[#F5F7FA] rounded-[6px] disabled:opacity-50"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={handleUpload}
            disabled={!file || isUploading || isOffline}
            className="min-h-[44px] sm:min-h-[38px] px-5 text-[13px] font-medium text-white bg-[#087F5B] hover:bg-[#066649] disabled:bg-slate-300 disabled:cursor-not-allowed rounded-[6px] inline-flex items-center justify-center gap-2 transition-colors"
          >
            {isUploading ? (
              <>
                <div className="w-4 h-4 border-2 border-white border-t-transparent rounded-full animate-spin" />
                Processing...
              </>
            ) : error ? (
              <>
                <RefreshCw className="w-4 h-4" strokeWidth={1.7} />
                Retry upload
              </>
            ) : (
              'Process & save'
            )}
          </button>
        </div>
      </div>
    </div>
  );
};
