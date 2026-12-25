import React from 'react';
import { NavLink } from 'react-router-dom';
import { Home, Receipt, BarChart3, User, ScanLine } from 'lucide-react';

interface MobileNavProps {
  onOpenUpload: () => void;
}

export const MobileNav: React.FC<MobileNavProps> = ({ onOpenUpload }) => {
  return (
    <nav
      aria-label="Primary mobile navigation"
      className="mobile-shell-only lg:hidden fixed bottom-0 left-0 right-0 z-40 bg-white border-t border-[#DDE3EA] px-2 pt-1.5 pb-[max(0.5rem,env(safe-area-inset-bottom))]"
    >
      <div className="grid grid-cols-5 items-end max-w-lg mx-auto w-full">
        <NavLink
          to="/dashboard"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center min-h-[48px] text-[11px] font-medium transition-colors ${
              isActive ? 'text-[#087F5B]' : 'text-[#64748B]'
            }`
          }
        >
          <Home className="w-5 h-5 mb-0.5" strokeWidth={1.75} />
          <span>Home</span>
        </NavLink>

        <NavLink
          to="/receipts"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center min-h-[48px] text-[11px] font-medium transition-colors ${
              isActive ? 'text-[#087F5B]' : 'text-[#64748B]'
            }`
          }
        >
          <Receipt className="w-5 h-5 mb-0.5" strokeWidth={1.75} />
          <span>Expenses</span>
        </NavLink>

        {/* Prominent Center Scan Button */}
        <div className="flex flex-col items-center justify-end">
          <button
            type="button"
            onClick={onOpenUpload}
            aria-label="Scan receipt"
            className="-mt-6 w-[52px] h-[52px] rounded-full bg-[#087F5B] hover:bg-[#066649] active:scale-95 text-white border-4 border-white shadow-sm flex items-center justify-center transition-transform"
          >
            <ScanLine className="w-6 h-6" strokeWidth={1.9} />
          </button>
          <span className="text-[11px] font-medium text-[#172B4D] mt-0.5 leading-tight">Scan</span>
        </div>

        <NavLink
          to="/reports"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center min-h-[48px] text-[11px] font-medium transition-colors ${
              isActive ? 'text-[#087F5B]' : 'text-[#64748B]'
            }`
          }
        >
          <BarChart3 className="w-5 h-5 mb-0.5" strokeWidth={1.75} />
          <span>Reports</span>
        </NavLink>

        <NavLink
          to="/settings"
          className={({ isActive }) =>
            `flex flex-col items-center justify-center min-h-[48px] text-[11px] font-medium transition-colors ${
              isActive ? 'text-[#087F5B]' : 'text-[#64748B]'
            }`
          }
        >
          <User className="w-5 h-5 mb-0.5" strokeWidth={1.75} />
          <span>Profile</span>
        </NavLink>
      </div>
    </nav>
  );
};
