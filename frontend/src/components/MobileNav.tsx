import React from 'react';
import { NavLink } from 'react-router-dom';
import { LayoutDashboard, Receipt, BarChart3, Camera, MessageSquare } from 'lucide-react';

interface MobileNavProps {
  onOpenUpload: () => void;
}

export const MobileNav: React.FC<MobileNavProps> = ({ onOpenUpload }) => {
  return (
    <div className="md:hidden fixed bottom-0 left-0 right-0 z-40 bg-white border-t border-[#DDE3EA] px-2 pt-1.5 pb-[max(0.5rem,env(safe-area-inset-bottom))]">
      <div className="flex items-center justify-around">
        <NavLink
          to="/dashboard"
          className={({ isActive }) =>
            `flex flex-col items-center p-1.5 text-[11px] font-medium ${isActive ? 'text-[#087F5B]' : 'text-[#64748B]'}`
          }
        >
          <LayoutDashboard className="w-[18px] h-[18px] mb-0.5" strokeWidth={1.6} />
          Overview
        </NavLink>

        <NavLink
          to="/receipts"
          className={({ isActive }) =>
            `flex flex-col items-center p-1.5 text-[11px] font-medium ${isActive ? 'text-[#087F5B]' : 'text-[#64748B]'}`
          }
        >
          <Receipt className="w-[18px] h-[18px] mb-0.5" strokeWidth={1.6} />
          Receipts
        </NavLink>

        <button
          type="button"
          onClick={onOpenUpload}
          className="flex flex-col items-center justify-center bg-[#087F5B] hover:bg-[#066649] text-white rounded-[6px] w-11 h-11"
          aria-label="Upload receipt"
        >
          <Camera className="w-5 h-5" strokeWidth={1.75} />
        </button>

        <NavLink
          to="/reports"
          className={({ isActive }) =>
            `flex flex-col items-center p-1.5 text-[11px] font-medium ${isActive ? 'text-[#087F5B]' : 'text-[#64748B]'}`
          }
        >
          <BarChart3 className="w-[18px] h-[18px] mb-0.5" strokeWidth={1.6} />
          Reports
        </NavLink>

        <NavLink
          to="/ask"
          className={({ isActive }) =>
            `flex flex-col items-center p-1.5 text-[11px] font-medium ${isActive ? 'text-[#087F5B]' : 'text-[#64748B]'}`
          }
        >
          <MessageSquare className="w-[18px] h-[18px] mb-0.5" strokeWidth={1.6} />
          Assistant
        </NavLink>
      </div>
    </div>
  );
};
