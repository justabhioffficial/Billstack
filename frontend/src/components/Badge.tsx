import React from 'react';
import { OcrStatus } from '../types';

interface BadgeProps {
  status: OcrStatus;
}

export const Badge: React.FC<BadgeProps> = ({ status }) => {
  switch (status) {
    case 'COMPLETED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-[#EEF7F4] text-[#16794A] border border-[#CFE7DC]">
          <span className="w-1.5 h-1.5 rounded-full bg-[#16794A]" aria-hidden="true" />
          Verified
        </span>
      );
    case 'NEEDS_REVIEW':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-[#FDF6E7] text-[#B7791F] border border-[#F0D9A8]">
          <span className="w-1.5 h-1.5 rounded-full bg-[#B7791F]" aria-hidden="true" />
          Needs review
        </span>
      );
    case 'PROCESSING':
    case 'UPLOADED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-[#F0F4FA] text-[#2457A7] border border-[#CEDBF0]">
          <span className="w-1.5 h-1.5 rounded-full bg-[#2457A7]" aria-hidden="true" />
          Processing
        </span>
      );
    case 'FAILED':
      return (
        <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded text-[11px] font-medium bg-[#FDF0EF] text-[#B42318] border border-[#F3C6C2]">
          <span className="w-1.5 h-1.5 rounded-full bg-[#B42318]" aria-hidden="true" />
          Failed
        </span>
      );
    default:
      return null;
  }
};
