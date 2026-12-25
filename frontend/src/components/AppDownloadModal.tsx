import React, { useState, useEffect } from 'react';
import { X, Download, Smartphone, QrCode, CheckCircle2, Share2, Copy, Check } from 'lucide-react';
import { analytics } from '../services/analytics';

interface AppDownloadModalProps {
  isOpen: boolean;
  onClose: () => void;
}

const DEFAULT_APK_URL = 'https://dhanvarya-api-proxy.justabhiofficial724.workers.dev/download/Dhanvarya.apk';
const APK_DOWNLOAD_URL = (import.meta as any).env?.VITE_ANDROID_APK_URL || DEFAULT_APK_URL;

export const AppDownloadModal: React.FC<AppDownloadModalProps> = ({ isOpen, onClose }) => {
  const [deferredPrompt, setDeferredPrompt] = useState<any>(null);
  const [isInstalled, setIsInstalled] = useState(false);
  const [copied, setCopied] = useState(false);
  const [apkCopied, setApkCopied] = useState(false);
  const [apkStarted, setApkStarted] = useState(false);
  const [showInstructions, setShowInstructions] = useState(false);

  const currentUrl = typeof window !== 'undefined' ? window.location.origin : 'https://dhanvarya-604b9.web.app';
  const hasRealApk = typeof APK_DOWNLOAD_URL === 'string' && APK_DOWNLOAD_URL.trim().length > 0;

  useEffect(() => {
    const handler = (e: Event) => {
      e.preventDefault();
      setDeferredPrompt(e);
    };
    window.addEventListener('beforeinstallprompt', handler);

    if (window.matchMedia('(display-mode: standalone)').matches) {
      setIsInstalled(true);
    }

    return () => window.removeEventListener('beforeinstallprompt', handler);
  }, []);

  if (!isOpen) return null;

  const handleInstallPWA = async () => {
    analytics.trackAppDownload('pwa');
    if (deferredPrompt) {
      try {
        deferredPrompt.prompt();
        const { outcome } = await deferredPrompt.userChoice;
        if (outcome === 'accepted') {
          setIsInstalled(true);
        }
        setDeferredPrompt(null);
        return;
      } catch {}
    }
    setShowInstructions(true);
  };

  const handleCopyLink = () => {
    navigator.clipboard.writeText(currentUrl);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  const handleCopyApkLink = () => {
    navigator.clipboard.writeText(APK_DOWNLOAD_URL);
    setApkCopied(true);
    setTimeout(() => setApkCopied(false), 2000);
  };

  const handleShareApp = async () => {
    if (navigator.share) {
      try {
        await navigator.share({
          title: 'Dhanvarya — Financial & Expense Management',
          text: 'Open Dhanvarya on your phone and install it to your home screen.',
          url: currentUrl,
        });
      } catch {}
    } else {
      handleCopyLink();
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center p-0 sm:p-4 bg-[#0D1D2F]/60"
      role="dialog"
      aria-modal="true"
      aria-label="Install Dhanvarya mobile app"
    >
      <div className="bg-white rounded-t-[10px] sm:rounded-[6px] border border-[#DDE3EA] max-w-md w-full overflow-hidden max-h-[92vh] overflow-y-auto">
        {/* Header */}
        <div className="px-5 py-4 bg-[#14283F] text-white flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 bg-[#1C3552] rounded-[6px] flex items-center justify-center">
              <Smartphone className="w-4 h-4 text-slate-200" strokeWidth={1.7} />
            </div>
            <div>
              <h2 className="text-[15px] font-semibold text-white">Install Dhanvarya on mobile</h2>
              <p className="text-[12px] text-slate-300">Android, iPhone, and desktop</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="p-1.5 rounded-[6px] text-slate-300 hover:text-white hover:bg-[#1C3552]"
          >
            <X className="w-4 h-4" strokeWidth={1.7} />
          </button>
        </div>

        {/* Body */}
        <div className="p-5 space-y-4">
          {/* Primary: Real 1-tap PWA Install */}
          <div className="p-4 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] space-y-3">
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-[13px] font-semibold text-[#172B4D]">
                  Install web app (recommended)
                </div>
                <p className="text-[12px] text-[#64748B] mt-0.5 leading-snug">
                  Runs full-screen from your phone home screen with instant updates and no app-store delay.
                </p>
              </div>
              {isInstalled && (
                <CheckCircle2 className="w-5 h-5 text-[#16794A] shrink-0" strokeWidth={1.8} />
              )}
            </div>
            <button
              type="button"
              onClick={handleInstallPWA}
              className="w-full py-2.5 bg-[#087F5B] hover:bg-[#066649] text-white text-[13px] font-medium rounded-[6px] flex items-center justify-center gap-2 transition-colors"
            >
              <Download className="w-4 h-4" strokeWidth={1.8} />
              {isInstalled ? 'Already installed on this device' : deferredPrompt ? 'Install Dhanvarya now' : 'Show install steps'}
            </button>
          </div>

          {/* Direct Android APK (signed TWA package served with application/vnd.android.package-archive) */}
          {hasRealApk && (
            <div className="space-y-2">
              <a
                href={APK_DOWNLOAD_URL}
                download="Dhanvarya.apk"
                onClick={() => {
                  analytics.trackAppDownload('android_apk');
                  setApkStarted(true);
                }}
                className="w-full p-3.5 rounded-[6px] border border-[#087F5B] hover:bg-[#EEF7F4] bg-white flex items-center gap-3 text-left transition-colors"
              >
                <div className="w-9 h-9 rounded-[6px] bg-[#EEF7F4] flex items-center justify-center shrink-0">
                  <Download className="w-4 h-4 text-[#087F5B]" strokeWidth={1.9} />
                </div>
                <div className="flex-1 min-w-0">
                  <div className="text-[13px] font-semibold text-[#172B4D]">Download Android APK</div>
                  <div className="text-[11px] text-[#64748B]">Signed installer · 1.7 MB · Android 8+</div>
                </div>
                <Download className="w-4 h-4 text-[#087F5B] shrink-0" strokeWidth={1.7} />
              </a>

              {apkStarted && (
                <div className="p-2.5 rounded-[6px] bg-[#EEF7F4] border border-[#B2DACB] text-[11px] text-[#14283F] leading-snug">
                  <strong>Download started.</strong> Check your browser downloads or <strong>Files → Downloads → Dhanvarya.apk</strong>. If this viewer blocks installers, copy the link below and open it in <strong>Chrome</strong> on Android.
                </div>
              )}

              <div className="flex items-center justify-between gap-2 text-[11px] text-[#64748B] px-0.5">
                <span className="truncate">Direct link for Android Chrome</span>
                <button
                  type="button"
                  onClick={handleCopyApkLink}
                  className="shrink-0 px-2.5 py-1 bg-white border border-[#DDE3EA] hover:border-[#14283F] text-[#172B4D] font-medium rounded-[6px] inline-flex items-center gap-1"
                >
                  {apkCopied ? <Check className="w-3 h-3 text-[#16794A]" /> : <Copy className="w-3 h-3" />}
                  {apkCopied ? 'Copied' : 'Copy APK link'}
                </button>
              </div>
            </div>
          )}

          {/* Step-by-step Mobile Install Instructions */}
          {(showInstructions || !deferredPrompt) && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-[12px]">
              <div className="p-3 rounded-[6px] border border-[#E8EDF2] bg-[#F8FAFC] space-y-1">
                <div className="font-semibold text-[#172B4D]">Android (Chrome)</div>
                <ol className="list-decimal pl-4 space-y-0.5 text-[#64748B]">
                  <li>Tap menu (⋮) in Chrome</li>
                  <li>Select <strong>Install app</strong> or <strong>Add to Home screen</strong></li>
                  <li>Confirm to add Dhanvarya</li>
                </ol>
              </div>
              <div className="p-3 rounded-[6px] border border-[#E8EDF2] bg-[#F8FAFC] space-y-1">
                <div className="font-semibold text-[#172B4D]">iPhone (Safari)</div>
                <ol className="list-decimal pl-4 space-y-0.5 text-[#64748B]">
                  <li>Tap the <strong>Share</strong> icon</li>
                  <li>Select <strong>Add to Home Screen</strong></li>
                  <li>Tap <strong>Add</strong></li>
                </ol>
              </div>
            </div>
          )}

          {/* QR Code Sync for Desktop -> Phone */}
          <div className="hidden sm:flex p-3.5 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] items-center justify-between gap-4">
            <div className="space-y-1.5 min-w-0">
              <div className="text-[12px] font-semibold text-[#172B4D] flex items-center gap-1.5">
                <QrCode className="w-4 h-4 text-[#14283F]" strokeWidth={1.6} />
                Open on your phone
              </div>
              <p className="text-[11px] text-[#64748B]">Scan this code with your phone camera.</p>
              <div className="flex items-center gap-2 pt-0.5">
                <button
                  type="button"
                  onClick={handleCopyLink}
                  className="px-2.5 py-1 bg-white border border-[#DDE3EA] hover:border-[#14283F] text-[#172B4D] text-[11px] font-medium rounded-[6px] flex items-center gap-1"
                >
                  {copied ? <Check className="w-3 h-3 text-[#16794A]" /> : <Copy className="w-3 h-3" />}
                  {copied ? 'Copied' : 'Copy link'}
                </button>
                <button
                  type="button"
                  onClick={handleShareApp}
                  className="px-2.5 py-1 bg-white border border-[#DDE3EA] hover:border-[#14283F] text-[#172B4D] text-[11px] font-medium rounded-[6px] flex items-center gap-1"
                >
                  <Share2 className="w-3 h-3" />
                  Share
                </button>
              </div>
            </div>
            <div className="w-20 h-20 bg-white p-1 border border-[#DDE3EA] rounded-[6px] shrink-0">
              <img
                src={`https://api.qrserver.com/v1/create-qr-code/?size=160x160&data=${encodeURIComponent(currentUrl)}`}
                alt="QR code to open Dhanvarya on mobile"
                className="w-full h-full object-contain"
              />
            </div>
          </div>

          {/* Mobile Share/Copy Row */}
          <div className="flex sm:hidden gap-2">
            <button
              type="button"
              onClick={handleCopyLink}
              className="flex-1 py-2 bg-white border border-[#DDE3EA] text-[#172B4D] text-[12px] font-medium rounded-[6px] flex items-center justify-center gap-1.5"
            >
              {copied ? <Check className="w-3.5 h-3.5 text-[#16794A]" /> : <Copy className="w-3.5 h-3.5" />}
              {copied ? 'Copied' : 'Copy link'}
            </button>
            <button
              type="button"
              onClick={handleShareApp}
              className="flex-1 py-2 bg-white border border-[#DDE3EA] text-[#172B4D] text-[12px] font-medium rounded-[6px] flex items-center justify-center gap-1.5"
            >
              <Share2 className="w-3.5 h-3.5" />
              Share link
            </button>
          </div>
        </div>

        {/* Footer */}
        <div className="px-5 py-3 bg-[#F8FAFC] border-t border-[#E8EDF2] flex justify-end">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-1.5 bg-white border border-[#DDE3EA] hover:bg-[#F5F7FA] text-[#172B4D] font-medium text-[12px] rounded-[6px]"
          >
            Close
          </button>
        </div>
      </div>
    </div>
  );
};
