import React, { useState, useEffect, useRef } from 'react';
import { useParams, useNavigate, Link } from 'react-router-dom';
import { Navbar } from '../../components/Navbar';
import { Sidebar } from '../../components/Sidebar';
import { MobileNav } from '../../components/MobileNav';
import { UploadModal } from '../../components/UploadModal';
import { Badge } from '../../components/Badge';
import { receiptApi, categoryApi, fetchAuthenticatedFileBlobUrl } from '../../services/api';
import { Receipt, Category } from '../../types';
import {
  ArrowLeft, Save, Trash2, ExternalLink, AlertCircle, CheckCircle2,
  Download, Eye, ZoomIn, ZoomOut, RotateCw, RefreshCw, Maximize2
} from 'lucide-react';
import { useAuth } from '../../contexts/AuthContext';
import { getDomainCategoriesForProfession } from '../../utils/professionCategories';

export const ReceiptDetailsPage: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();

  const { user } = useAuth();
  const [customCategoryName, setCustomCategoryName] = useState('');
  const domainCategories = getDomainCategoriesForProfession(user?.businessType);

  const [receipt, setReceipt] = useState<Receipt | null>(null);
  const [categories, setCategories] = useState<Category[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isSaving, setIsSaving] = useState(false);
  const [isUploadOpen, setIsUploadOpen] = useState(false);
  const [saveSuccess, setSaveSuccess] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);

  // Form State
  const [vendorName, setVendorName] = useState('');
  const [receiptDate, setReceiptDate] = useState('');
  const [totalAmount, setTotalAmount] = useState<number | ''>('');
  const [taxAmount, setTaxAmount] = useState<number | ''>('');
  const [currency, setCurrency] = useState('INR');
  const [receiptNumber, setReceiptNumber] = useState('');
  const [paymentMode, setPaymentMode] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [isBusiness, setIsBusiness] = useState(true);
  const [showAuditDetails, setShowAuditDetails] = useState(false);
  const [showRawText, setShowRawText] = useState(false);

  // Interactive Document Viewer State (Zoom / Rotate / Pan)
  const [zoomLevel, setZoomLevel] = useState(1.0);
  const [rotation, setRotation] = useState(0);
  const [position, setPosition] = useState({ x: 0, y: 0 });
  const [isDragging, setIsDragging] = useState(false);
  const [dragStart, setDragStart] = useState({ x: 0, y: 0 });
  const [imageError, setImageError] = useState(false);
  const [fileBlobUrl, setFileBlobUrl] = useState<string | null>(null);

  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!id) return;
    const loadData = async () => {
      setIsLoading(true);
      setImageError(false);
      try {
        const [res, catRes] = await Promise.all([
          receiptApi.getReceiptById(id),
          categoryApi.getCategories()
        ]);

        if (res.data.success) {
          const r = res.data.data;
          setReceipt(r);
          setVendorName(r.vendorName || '');
          setReceiptDate(r.receiptDate || '');
          setTotalAmount(r.totalAmount != null ? r.totalAmount : '');
          setTaxAmount(r.taxAmount != null ? r.taxAmount : '');
          setCurrency(r.currency || 'INR');
          setReceiptNumber(r.receiptNumber || '');
          // NEVER silently fabricate 'UPI' when OCR did not find a payment mode!
          setPaymentMode(r.paymentMode || '');
          setCategoryId(r.categoryId || '');
          setIsBusiness(typeof r.isBusiness === 'boolean' ? r.isBusiness : Boolean((r as any).business ?? true));
        }

        if (catRes.data.success) {
          setCategories(catRes.data.data);
        }
      } catch (e) {
        navigate('/receipts');
      }
      setIsLoading(false);
    };
    loadData();
  }, [id]);

  useEffect(() => {
    if (!receipt?.fileUrl) {
      setFileBlobUrl(null);
      return;
    }
    let active = true;
    let createdUrl: string | null = null;
    fetchAuthenticatedFileBlobUrl(receipt.fileUrl)
      .then(({ url }) => {
        if (active) {
          createdUrl = url;
          setFileBlobUrl(url);
        } else {
          window.URL.revokeObjectURL(url);
        }
      })
      .catch(() => {
        if (active) setImageError(true);
      });
    return () => {
      active = false;
      if (createdUrl) window.URL.revokeObjectURL(createdUrl);
    };
  }, [receipt?.fileUrl]);

  const handleZoomIn = () => setZoomLevel((prev) => Math.min(prev + 0.25, 4.0));
  const handleZoomOut = () => setZoomLevel((prev) => Math.max(prev - 0.25, 0.5));
  const handleRotate = () => setRotation((prev) => (prev + 90) % 360);
  const handleReset = () => {
    setZoomLevel(1.0);
    setRotation(0);
    setPosition({ x: 0, y: 0 });
  };

  const handleMouseDown = (e: React.MouseEvent) => {
    if (zoomLevel <= 1.0) return;
    setIsDragging(true);
    setDragStart({ x: e.clientX - position.x, y: e.clientY - position.y });
  };

  const handleMouseMove = (e: React.MouseEvent) => {
    if (!isDragging) return;
    setPosition({
      x: e.clientX - dragStart.x,
      y: e.clientY - dragStart.y
    });
  };

  const handleMouseUp = () => setIsDragging(false);

  const handleWheel = (e: React.WheelEvent) => {
    e.preventDefault();
    if (e.deltaY < 0) {
      handleZoomIn();
    } else {
      handleZoomOut();
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!id) return;
    setIsSaving(true);
    setSaveSuccess(false);
    setSaveError(null);

    try {
      let finalCategoryId = categoryId;

      if (categoryId === 'custom_category_new' && customCategoryName.trim()) {
        const catRes = await categoryApi.createCategory({ name: customCategoryName.trim() });
        if (catRes.data.success) {
          finalCategoryId = catRes.data.data.id;
          setCategories((prev) => [...prev, catRes.data.data]);
          setCategoryId(finalCategoryId);
        }
      } else if (categoryId.startsWith('domain_cat_')) {
        const domainCatName = categoryId.replace('domain_cat_', '');
        const existingCat = categories.find((c) => c.name.toLowerCase() === domainCatName.toLowerCase());
        if (existingCat) {
          finalCategoryId = existingCat.id;
        } else {
          const catRes = await categoryApi.createCategory({ name: domainCatName });
          if (catRes.data.success) {
            finalCategoryId = catRes.data.data.id;
            setCategories((prev) => [...prev, catRes.data.data]);
            setCategoryId(finalCategoryId);
          }
        }
      }

      const res = await receiptApi.updateReceipt(id, {
        vendorName,
        receiptDate,
        totalAmount: totalAmount === '' ? null : totalAmount,
        taxAmount: taxAmount === '' ? null : taxAmount,
        currency,
        receiptNumber,
        paymentMode,
        categoryId: finalCategoryId,
        isBusiness
      });

      if (res.data.success) {
        const updated = res.data.data;
        setReceipt(updated);
        setIsBusiness(typeof updated.isBusiness === 'boolean' ? updated.isBusiness : Boolean((updated as any).business ?? isBusiness));
        setSaveSuccess(true);
        setTimeout(() => setSaveSuccess(false), 3000);
      }
    } catch (err: any) {
      const msg = err.response?.data?.message || 'Failed to update receipt details.';
      setSaveError(msg);
    }
    setIsSaving(false);
  };

  const handleDelete = async () => {
    if (!id || !window.confirm('Are you sure you want to delete this receipt?')) return;
    try {
      await receiptApi.deleteReceipt(id);
      navigate('/receipts');
    } catch (ignored) {}
  };

  const getFieldMeta = (name: string) => receipt?.fields?.find((f) => f.fieldName === name);

  const renderFieldBadge = (name: string, required = false) => {
    const meta = getFieldMeta(name);
    if (!meta) return null;
    if (meta.manuallyCorrected) {
      return (
        <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-indigo-50 text-indigo-700 border border-indigo-200">
          Edited
        </span>
      );
    }
    if (meta.validationStatus === 'INVALID' || (required && (!meta.fieldValue || meta.fieldValue === 'Unknown Vendor'))) {
      return (
        <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-rose-50 text-rose-700 border border-rose-200">
          Missing
        </span>
      );
    }
    if (meta.validationStatus === 'WARNING') {
      return (
        <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-amber-50 text-amber-800 border border-amber-200">
          Verify
        </span>
      );
    }
    if (meta.fieldValue) {
      return (
        <span className="text-[9px] font-bold px-1.5 py-0.5 rounded bg-emerald-50 text-emerald-700 border border-emerald-200">
          Verified
        </span>
      );
    }
    return null;
  };

  const getFieldBorderClass = (name: string, required = false) => {
    const meta = getFieldMeta(name);
    if (!meta) return 'border-slate-300';
    if (meta.validationStatus === 'INVALID' || (required && (!meta.fieldValue || meta.fieldValue === 'Unknown Vendor'))) {
      return 'border-rose-400 bg-rose-50/30';
    }
    if (meta.validationStatus === 'WARNING') {
      return 'border-amber-400 bg-amber-50/30';
    }
    return 'border-slate-300';
  };

  if (isLoading || !receipt) {
    return (
      <div className="min-h-screen bg-slate-50 flex items-center justify-center">
        <div className="w-8 h-8 border-4 border-brand-600 border-t-transparent rounded-full animate-spin"></div>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-surface flex flex-col font-sans">
      <Navbar />

      <div className="flex-1 flex max-w-7xl w-full mx-auto">
        <Sidebar onOpenUpload={() => setIsUploadOpen(true)} />

        <main className="flex-1 p-4 sm:p-6 lg:p-8 space-y-6 pb-28 lg:pb-8">
          {/* Back & Status Header */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div className="flex items-center gap-3">
              <Link to="/receipts" className="p-2 bg-white border border-slate-200 rounded-lg hover:bg-slate-50 transition-colors">
                <ArrowLeft className="w-4 h-4 text-slate-600" />
              </Link>
              <div>
                <h1 className="text-xl font-bold text-slate-900">{receipt.vendorName || 'Receipt Review'}</h1>
                <span className="text-xs text-slate-500 font-mono">ID: {receipt.id}</span>
              </div>
            </div>

            <div className="flex items-center gap-3">
              <Badge status={receipt.ocrStatus} />
              <button
                onClick={handleDelete}
                className="p-2 text-rose-600 hover:bg-rose-50 border border-rose-200 rounded-lg text-xs font-semibold flex items-center gap-1 transition-colors"
              >
                <Trash2 className="w-4 h-4" />
                Delete
              </button>
            </div>
          </div>

          {/* Specific Financial / OCR Review Warning (shown ONLY when validation genuinely flags an issue!) */}
          {(receipt.ocrStatus === 'NEEDS_REVIEW' || receipt.validationStatus === 'WARNING' || receipt.validationStatus === 'INVALID') && (
            <div className={`p-4 border rounded-xl text-xs flex items-start gap-3 ${
              receipt.validationStatus === 'INVALID'
                ? 'bg-rose-50 border-rose-200 text-rose-900'
                : 'bg-amber-50 border-amber-200 text-amber-900'
            }`}>
              <AlertCircle className={`w-5 h-5 shrink-0 mt-0.5 ${
                receipt.validationStatus === 'INVALID' ? 'text-rose-600' : 'text-amber-600'
              }`} />
              <div className="space-y-1">
                <h4 className="font-bold text-sm">
                  {receipt.validationStatus === 'INVALID'
                    ? 'Required receipt details need correction'
                    : 'Please verify flagged details'}
                </h4>
                {receipt.validationIssues && receipt.validationIssues.length > 0 ? (
                  <ul className="list-disc pl-4 space-y-0.5 text-xs">
                    {receipt.validationIssues.map((issue, idx) => (
                      <li key={idx}>{issue}</li>
                    ))}
                  </ul>
                ) : (
                  <p className="mt-0.5">
                    Some extracted fields have lower confidence or missing values. Please verify the amount, date, and vendor details against the receipt preview before saving.
                  </p>
                )}
              </div>
            </div>
          )}

          {saveSuccess && (
            <div className="p-3 bg-emerald-50 border border-emerald-200 rounded-xl text-emerald-800 text-xs flex items-center gap-2">
              <CheckCircle2 className="w-4 h-4 text-emerald-600" />
              <span>Receipt details updated successfully!</span>
            </div>
          )}

          {saveError && (
            <div className="p-3 bg-rose-50 border border-rose-200 rounded-xl text-rose-800 text-xs flex items-center gap-2">
              <AlertCircle className="w-4 h-4 text-rose-600 shrink-0" />
              <span className="font-semibold">{saveError}</span>
            </div>
          )}

          {/* Side-by-Side Review Grid */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* LEFT: Interactive Receipt Viewport */}
            <div className="bg-white p-5 rounded-xl border border-slate-200 shadow-xs space-y-4 flex flex-col">
              <div className="flex flex-wrap justify-between items-center pb-3 border-b border-slate-100 gap-2">
                <h3 className="font-bold text-slate-900 text-sm flex items-center gap-2">
                  <Eye className="w-4 h-4 text-brand-600" />
                  Original Receipt Document
                </h3>

                {/* Zoom & Rotate Controls */}
                <div className="flex items-center gap-1.5 bg-slate-100 p-1 rounded-lg border border-slate-200">
                  <button
                    type="button"
                    onClick={handleZoomIn}
                    title="Zoom In (+)"
                    className="p-1.5 hover:bg-white text-slate-700 rounded transition-colors"
                  >
                    <ZoomIn className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={handleZoomOut}
                    title="Zoom Out (-)"
                    className="p-1.5 hover:bg-white text-slate-700 rounded transition-colors"
                  >
                    <ZoomOut className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={handleRotate}
                    title="Rotate 90°"
                    className="p-1.5 hover:bg-white text-slate-700 rounded transition-colors"
                  >
                    <RotateCw className="w-4 h-4" />
                  </button>
                  <button
                    type="button"
                    onClick={handleReset}
                    title="Reset Zoom"
                    className="px-2 py-0.5 text-[11px] font-mono font-bold bg-white text-slate-800 rounded border border-slate-200 hover:bg-slate-50 transition-colors"
                  >
                    {Math.round(zoomLevel * 100)}%
                  </button>
                </div>
              </div>

              {/* Viewport Box */}
              <div
                ref={containerRef}
                onMouseDown={handleMouseDown}
                onMouseMove={handleMouseMove}
                onMouseUp={handleMouseUp}
                onMouseLeave={handleMouseUp}
                onWheel={handleWheel}
                className={`relative bg-slate-950 rounded-[6px] p-3 min-h-[280px] sm:min-h-[460px] max-h-[560px] flex items-center justify-center overflow-hidden border border-slate-800 select-none ${
                  zoomLevel > 1.0 ? (isDragging ? 'cursor-grabbing' : 'cursor-grab') : 'cursor-default'
                }`}
              >
                {receipt.mimeType.includes('pdf') ? (
                  fileBlobUrl ? (
                    <iframe
                      src={fileBlobUrl}
                      className="w-full h-[480px] rounded bg-white"
                      title="Receipt PDF"
                    />
                  ) : (
                    <div className="text-xs text-slate-400">Loading document preview...</div>
                  )
                ) : imageError ? (
                  <div className="flex flex-col items-center gap-3 p-6 text-center text-slate-400">
                    <AlertCircle className="w-10 h-10 text-rose-500" />
                    <div>
                      <p className="text-sm font-semibold text-slate-200">Unable to load image directly</p>
                      <p className="text-xs text-slate-400 mt-1">Click below to open the original stored file</p>
                    </div>
                    {fileBlobUrl && (
                      <a
                        href={fileBlobUrl}
                        download={receipt.originalFilename}
                        className="px-4 py-2 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-xs rounded-lg transition-colors flex items-center gap-1.5"
                      >
                        <ExternalLink className="w-3.5 h-3.5" />
                        Download Full Document
                      </a>
                    )}
                  </div>
                ) : (
                  <div
                    style={{
                      transform: `translate(${position.x}px, ${position.y}px) scale(${zoomLevel}) rotate(${rotation}deg)`,
                      transition: isDragging ? 'none' : 'transform 0.15s ease-out',
                      transformOrigin: 'center center'
                    }}
                    className="max-h-full flex items-center justify-center"
                  >
                    {fileBlobUrl ? (
                      <img
                        src={fileBlobUrl}
                        alt={receipt.vendorName || 'Receipt'}
                        onError={() => setImageError(true)}
                        className="max-h-[480px] object-contain rounded shadow-2xl pointer-events-none"
                      />
                    ) : (
                      <div className="text-xs text-slate-400">Loading receipt preview...</div>
                    )}
                  </div>
                )}
              </div>

              {/* Viewport Footer Info */}
              <div className="text-[11px] text-slate-500 flex justify-between items-center pt-1 border-t border-slate-100">
                <span>Filename: <strong className="text-slate-700">{receipt.originalFilename}</strong></span>
                <div className="flex items-center gap-3">
                  <span>Size: <strong>{(receipt.fileSize / 1024).toFixed(1)} KB</strong></span>
                  {fileBlobUrl && (
                    <a
                      href={fileBlobUrl}
                      download={receipt.originalFilename}
                      className="text-brand-600 hover:underline flex items-center gap-1 font-semibold"
                    >
                      <Download className="w-3 h-3" />
                      Full File
                    </a>
                  )}
                </div>
              </div>
            </div>

            {/* RIGHT: Editable Extraction Form */}
            <div className="bg-white p-5 rounded-xl border border-slate-200 shadow-xs">
              <form onSubmit={handleSave} className="space-y-4">
                <h3 className="font-bold text-slate-900 text-sm pb-3 border-b border-slate-100">
                  Extracted Information
                </h3>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Vendor Name *
                      </label>
                      {renderFieldBadge('vendor', true)}
                    </div>
                    <input
                      type="text"
                      required
                      value={vendorName}
                      onChange={(e) => setVendorName(e.target.value)}
                      className={`w-full px-3.5 py-2 bg-slate-50 border rounded-lg text-xs focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 font-semibold ${getFieldBorderClass('vendor', true)}`}
                    />
                  </div>

                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Receipt Date *
                      </label>
                      {renderFieldBadge('date', true)}
                    </div>
                    <input
                      type="date"
                      required
                      value={receiptDate}
                      onChange={(e) => setReceiptDate(e.target.value)}
                      className={`w-full px-3.5 py-2 bg-slate-50 border rounded-lg text-xs focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 font-medium ${getFieldBorderClass('date', true)}`}
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Total Amount ({currency}) *
                      </label>
                      {renderFieldBadge('total', true)}
                    </div>
                    <input
                      type="number"
                      inputMode="decimal"
                      step="0.01"
                      min="0.01"
                      required
                      value={totalAmount}
                      onChange={(e) => setTotalAmount(e.target.value === '' ? '' : parseFloat(e.target.value))}
                      className={`w-full min-h-[44px] sm:min-h-[38px] px-3.5 py-2 bg-slate-50 border rounded-[6px] text-base sm:text-xs font-bold text-slate-900 tabular-nums focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 ${getFieldBorderClass('total', true)}`}
                    />
                  </div>

                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Tax / GST Amount ({currency})
                      </label>
                      {renderFieldBadge('tax', false)}
                    </div>
                    <input
                      type="number"
                      inputMode="decimal"
                      step="0.01"
                      min="0"
                      value={taxAmount}
                      onChange={(e) => setTaxAmount(e.target.value === '' ? '' : parseFloat(e.target.value))}
                      className={`w-full min-h-[44px] sm:min-h-[38px] px-3.5 py-2 bg-slate-50 border rounded-[6px] text-base sm:text-xs font-semibold tabular-nums focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 ${getFieldBorderClass('tax', false)}`}
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Expense Category
                      </label>
                      {user?.businessType && (
                        <span className="text-[9px] bg-brand-50 text-brand-700 font-bold px-1.5 py-0.5 rounded border border-brand-200">
                          {user.businessType}
                        </span>
                      )}
                    </div>

                    <select
                      value={categoryId}
                      onChange={(e) => setCategoryId(e.target.value)}
                      className="w-full px-3.5 py-2 bg-slate-50 border border-slate-300 rounded-lg text-xs focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 font-medium"
                    >
                      <option value="">Uncategorized</option>
                      
                      <optgroup label={`🌟 Recommended for ${user?.businessType || 'Your Field'}`}>
                        {domainCategories.map((name) => {
                          const existing = categories.find((c) => c.name.toLowerCase() === name.toLowerCase());
                          const val = existing ? existing.id : `domain_cat_${name}`;
                          return (
                            <option key={name} value={val}>
                              {name}
                            </option>
                          );
                        })}
                      </optgroup>

                      {categories.filter((c) => !domainCategories.some((d) => d.toLowerCase() === c.name.toLowerCase())).length > 0 && (
                        <optgroup label="General / Other Saved Categories">
                          {categories
                            .filter((c) => !domainCategories.some((d) => d.toLowerCase() === c.name.toLowerCase()))
                            .map((c) => (
                              <option key={c.id} value={c.id}>
                                {c.name}
                              </option>
                            ))}
                        </optgroup>
                      )}

                      <option value="custom_category_new">+ Write Custom Category...</option>
                    </select>

                    {categoryId === 'custom_category_new' && (
                      <div className="mt-2">
                        <input
                          type="text"
                          required
                          value={customCategoryName}
                          onChange={(e) => setCustomCategoryName(e.target.value)}
                          placeholder="Type custom category (e.g. AWS Servers, Medical Supplies)..."
                          className="w-full px-3.5 py-2 bg-white border border-brand-400 rounded-lg text-xs font-semibold text-slate-800 focus:outline-none focus:ring-2 focus:ring-brand-500"
                        />
                        <p className="text-[10px] text-slate-500 mt-1">This custom category will be created and saved in your database.</p>
                      </div>
                    )}
                  </div>

                  <div>
                    <div className="flex items-center justify-between mb-1">
                      <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                        Payment Mode
                      </label>
                      {renderFieldBadge('paymentMode', false)}
                    </div>
                    <select
                      value={paymentMode}
                      onChange={(e) => setPaymentMode(e.target.value)}
                      className="w-full px-3.5 py-2 bg-slate-50 border border-slate-300 rounded-lg text-xs focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500 font-medium"
                    >
                      <option value="">Not specified</option>
                      <option value="UPI">UPI (GPay / PhonePe / Paytm)</option>
                      <option value="CARD">Credit / Debit Card</option>
                      <option value="CASH">Cash</option>
                      <option value="NET_BANKING">Net Banking / NEFT</option>
                      <option value="WALLET">Wallet</option>
                      <option value="OTHER">Other</option>
                    </select>
                  </div>
                </div>

                <div>
                  <div className="flex items-center justify-between mb-1">
                    <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider">
                      Invoice / Receipt Number
                    </label>
                    {renderFieldBadge('invoiceNo', false)}
                  </div>
                  <input
                    type="text"
                    value={receiptNumber}
                    onChange={(e) => setReceiptNumber(e.target.value)}
                    placeholder="e.g. INV-2026-0491"
                    className="w-full px-3.5 py-2 bg-slate-50 border border-slate-300 rounded-lg text-xs font-mono font-semibold focus:bg-white focus:outline-none focus:ring-2 focus:ring-brand-500"
                  />
                </div>

                {/* Business vs Personal Toggle */}
                <div className="pt-2">
                  <label className="block text-xs font-semibold text-slate-700 uppercase tracking-wider mb-2">
                    Expense Classification
                  </label>
                  <div className="grid grid-cols-2 gap-3">
                    <button
                      type="button"
                      onClick={() => setIsBusiness(true)}
                      className={`py-2 px-3 rounded-lg text-xs font-semibold border transition-colors ${
                        isBusiness ? 'bg-brand-600 text-white border-brand-600' : 'bg-slate-50 text-slate-700 border-slate-200'
                      }`}
                    >
                      Business Expense
                    </button>
                    <button
                      type="button"
                      onClick={() => setIsBusiness(false)}
                      className={`py-2 px-3 rounded-lg text-xs font-semibold border transition-colors ${
                        !isBusiness ? 'bg-slate-800 text-white border-slate-800' : 'bg-slate-50 text-slate-700 border-slate-200'
                      }`}
                    >
                      Personal Expense
                    </button>
                  </div>
                </div>

                <div className="pt-4 border-t border-slate-100 flex items-center justify-between gap-3">
                  <button
                    type="button"
                    onClick={() => setShowAuditDetails((v) => !v)}
                    className="text-[11px] font-semibold text-slate-500 hover:text-brand-600 transition-colors"
                  >
                    {showAuditDetails ? 'Hide Extraction & Audit Details' : 'View Extraction & Audit Details'}
                  </button>
                  <button
                    type="submit"
                    disabled={isSaving}
                    className="px-5 py-2.5 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-xs rounded-lg shadow-xs transition-colors flex items-center gap-2"
                  >
                    <Save className="w-4 h-4" />
                    {isSaving ? 'Saving...' : 'Save Receipt Changes'}
                  </button>
                </div>

                {showAuditDetails && (
                  <div className="mt-4 p-4 bg-slate-50 border border-slate-200 rounded-lg space-y-3 text-xs">
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      <div>
                        <span className="text-[10px] text-slate-500 uppercase font-semibold block">OCR Engine</span>
                        <span className="font-mono font-bold text-slate-800">{receipt.ocrEngine || 'N/A'}</span>
                      </div>
                      <div>
                        <span className="text-[10px] text-slate-500 uppercase font-semibold block">Engine Confidence</span>
                        <span className="font-mono font-bold text-slate-800">
                          {receipt.ocrEngineConfidence != null ? `${Number(receipt.ocrEngineConfidence).toFixed(1)}%` : 'N/A'}
                        </span>
                      </div>
                      <div>
                        <span className="text-[10px] text-slate-500 uppercase font-semibold block">Validation</span>
                        <span className={`font-bold ${
                          receipt.validationStatus === 'VALID'
                            ? 'text-emerald-700'
                            : receipt.validationStatus === 'INVALID'
                              ? 'text-rose-700'
                              : 'text-amber-700'
                        }`}>
                          {receipt.validationStatus || 'VALID'}
                        </span>
                      </div>
                      {receipt.subtotalAmount != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">Subtotal</span>
                          <span className="font-mono text-slate-800">{receipt.subtotalAmount.toFixed(2)}</span>
                        </div>
                      )}
                      {receipt.cgstAmount != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">CGST</span>
                          <span className="font-mono text-slate-800">{receipt.cgstAmount.toFixed(2)}</span>
                        </div>
                      )}
                      {receipt.sgstAmount != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">SGST</span>
                          <span className="font-mono text-slate-800">{receipt.sgstAmount.toFixed(2)}</span>
                        </div>
                      )}
                      {receipt.igstAmount != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">IGST</span>
                          <span className="font-mono text-slate-800">{receipt.igstAmount.toFixed(2)}</span>
                        </div>
                      )}
                      {receipt.discountAmount != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">Discount</span>
                          <span className="font-mono text-slate-800">-{receipt.discountAmount.toFixed(2)}</span>
                        </div>
                      )}
                      {receipt.additionalCharges != null && (
                        <div>
                          <span className="text-[10px] text-slate-500 uppercase font-semibold block">Charges</span>
                          <span className="font-mono text-slate-800">{receipt.additionalCharges.toFixed(2)}</span>
                        </div>
                      )}
                    </div>

                    {receipt.fields && receipt.fields.some((f) => f.manuallyCorrected) && (
                      <div className="pt-2 border-t border-slate-200">
                        <span className="text-[10px] text-slate-500 uppercase font-semibold block mb-1">
                          Manual Corrections (Original OCR Preserved)
                        </span>
                        <ul className="space-y-1 text-[11px] font-mono text-slate-700">
                          {receipt.fields.filter((f) => f.manuallyCorrected).map((f) => (
                            <li key={f.fieldName}>
                              <strong>{f.fieldName}:</strong> {f.originalValue ?? '(empty)'} → {f.fieldValue ?? '(empty)'}
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}

                    {receipt.ocrRawText && (
                      <div className="pt-2 border-t border-slate-200">
                        <button
                          type="button"
                          onClick={() => setShowRawText((v) => !v)}
                          className="text-[11px] font-semibold text-brand-600 hover:underline"
                        >
                          {showRawText ? 'Hide Raw OCR Text' : 'Show Raw OCR Text'}
                        </button>
                        {showRawText && (
                          <pre className="mt-2 p-2.5 bg-slate-900 text-slate-100 rounded text-[10px] max-h-48 overflow-auto whitespace-pre-wrap">
                            {receipt.ocrRawText}
                          </pre>
                        )}
                      </div>
                    )}
                  </div>
                )}
              </form>
            </div>
          </div>
        </main>
      </div>

      <MobileNav onOpenUpload={() => setIsUploadOpen(true)} />
      <UploadModal
        isOpen={isUploadOpen}
        onClose={() => setIsUploadOpen(false)}
      />
    </div>
  );
};
