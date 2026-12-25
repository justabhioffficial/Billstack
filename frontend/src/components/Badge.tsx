import React from 'react';
import { OcrStatus } from '../types';
import { CheckCircle2, AlertCircle, Clock, FileWarning } from 'lucide-react';

interface BadgeProps {
  status: OcrStatus;
}

export const Badge: React.FC<BadgeProps> = ({ status }) => {
  switch (status) {
    case 'COMPLETED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md text-[11px] font-medium bg-emerald-50 text-emerald-800 border border-emerald-200/80">
          <CheckCircle2 className="w-3 h-3 text-emerald-600" strokeWidth={2} />
          Completed
        </span>
      );
    case 'NEEDS_REVIEW':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md text-[11px] font-medium bg-gold-100 text-amber-900 border border-amber-200">
          <AlertCircle className="w-3 h-3 text-gold-600" strokeWidth={2} />
          Needs Review
        </span>
      );
    case 'PROCESSING':
    case 'UPLOADED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md text-[11px] font-medium bg-slate-100 text-navy-700 border border-slate-200">
          <Clock className="w-3 h-3 text-navy-700" strokeWidth={2} />
          Processing
        </span>
      );
    case 'FAILED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded-md text-[11px] font-medium bg-rose-50 text-rose-800 border border-rose-200">
          <FileWarning className="w-3 h-3 text-rose-600" strokeWidth={2} />
          Failed
        </span>
      );
    default:
      return null;
  }
};
