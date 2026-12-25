import React, { useState, useEffect } from 'react';
import { NavLink } from 'react-router-dom';
import {
  LayoutDashboard, Receipt, BarChart3, Tags, CreditCard, Settings,
  ShieldAlert, Plus, PieChart, Store, FileCheck, Calculator,
  Sparkles, Gift, TrendingUp, X
} from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';

interface SidebarProps {
  onOpenUpload: () => void;
}

export const Sidebar: React.FC<SidebarProps> = ({ onOpenUpload }) => {
  const { user } = useAuth();
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [isDesktopVisible, setIsDesktopVisible] = useState(true);

  useEffect(() => {
    const handleToggle = () => {
      if (window.innerWidth >= 768) {
        setIsDesktopVisible((prev) => !prev);
      } else {
        setIsMobileOpen((prev) => !prev);
      }
    };
    window.addEventListener('toggle-mobile-sidebar', handleToggle);
    return () => window.removeEventListener('toggle-mobile-sidebar', handleToggle);
  }, []);

  const primaryItems = [
    { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard },
    { to: '/receipts', label: 'Receipts & Expenses', icon: Receipt },
    { to: '/intelligence', label: 'Expense Intelligence', icon: PieChart },
    { to: '/vendors', label: 'Vendor Intelligence', icon: Store },
    { to: '/monthly-review', label: 'Executive Review', icon: FileCheck },
    { to: '/ca-review', label: 'CA Checklist', icon: Calculator },
    { to: '/ask', label: 'Ask Dhanvarya', icon: Sparkles },
    { to: '/referrals', label: 'Refer & Earn', icon: Gift },
  ];

  const secondaryItems = [
    { to: '/reports', label: 'Reports & Analytics', icon: BarChart3 },
    { to: '/categories', label: 'Categories & Rules', icon: Tags },
    { to: '/billing', label: 'Billing & Plan', icon: CreditCard },
    { to: '/settings', label: 'Settings', icon: Settings },
  ];

  const adminItems = user?.role === 'ADMIN'
    ? [
        { to: '/admin/founder-dashboard', label: 'Founder Dashboard', icon: TrendingUp },
        { to: '/admin', label: 'Admin Health', icon: ShieldAlert },
      ]
    : [];

  const renderGroup = (items: typeof primaryItems, onItemClick?: () => void) => (
    <div className="space-y-0.5">
      {items.map((item) => {
        const Icon = item.icon;
        return (
          <NavLink
            key={item.to}
            to={item.to}
            onClick={onItemClick}
            className={({ isActive }) =>
              `flex items-center gap-3 px-3 py-2 rounded-md text-[13px] font-medium transition-colors border-l-2 ${
                isActive
                  ? 'bg-white/10 text-white border-brand-500'
                  : 'text-slate-300 border-transparent hover:bg-navy-800 hover:text-white'
              }`
            }
          >
            <Icon className="w-4 h-4 shrink-0 opacity-90" strokeWidth={1.75} />
            <span className="truncate">{item.label}</span>
          </NavLink>
        );
      })}
    </div>
  );

  const renderNavList = (onItemClick?: () => void) => (
    <nav className="space-y-4">
      {renderGroup(primaryItems, onItemClick)}
      <div className="border-t border-navy-800 pt-3">
        {renderGroup(secondaryItems, onItemClick)}
      </div>
      {adminItems.length > 0 && (
        <div className="border-t border-navy-800 pt-3">
          {renderGroup(adminItems, onItemClick)}
        </div>
      )}
    </nav>
  );

  return (
    <>
      {/* Desktop Midnight Navy Sidebar */}
      {isDesktopVisible && (
        <aside className="hidden md:flex flex-col w-60 bg-navy-900 border-r border-navy-950 min-h-[calc(100vh-4rem)] p-3.5 justify-between shrink-0">
          <div className="space-y-4">
            <button
              onClick={onOpenUpload}
              className="w-full flex items-center justify-center gap-2 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-sm py-2.5 px-4 rounded-md transition-colors"
            >
              <Plus className="w-4 h-4" strokeWidth={2} />
              Upload Receipt
            </button>

            {renderNavList()}
          </div>

          <div className="pt-4 border-t border-navy-800">
            <div className="bg-navy-800/80 border border-white/10 rounded-md p-3">
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-semibold text-white">Free Plan</span>
                <span className="text-slate-300 font-medium tabular-nums">20 / mo</span>
              </div>
              <p className="text-[11px] text-slate-400 mb-2.5 leading-snug">
                Unlimited uploads & tax-ready exports on Pro.
              </p>
              <NavLink
                to="/billing"
                className="block text-center text-xs font-semibold text-white bg-brand-600 hover:bg-brand-700 py-1.5 rounded-md transition-colors"
              >
                Upgrade for ₹99/mo
              </NavLink>
            </div>
          </div>
        </aside>
      )}

      {/* Mobile Midnight Navy Slide-Over Drawer */}
      {isMobileOpen && (
        <div className="fixed inset-0 z-50 md:hidden flex">
          <div
            className="fixed inset-0 bg-navy-950/60 transition-opacity"
            onClick={() => setIsMobileOpen(false)}
          />

          <div className="relative flex-1 max-w-xs w-full bg-navy-900 flex flex-col justify-between p-4 z-10 h-full overflow-y-auto border-r border-navy-950">
            <div className="space-y-4">
              <div className="flex items-center justify-between pb-3 border-b border-navy-800">
                <div className="bg-white rounded-md px-2 py-1">
                  <img src="/logo.png" alt="Dhanvarya Logo" className="h-8 w-auto object-contain" />
                </div>
                <button
                  onClick={() => setIsMobileOpen(false)}
                  className="p-2 rounded-md text-slate-300 hover:text-white hover:bg-navy-800 transition-colors"
                  title="Hide Menu"
                  aria-label="Hide Menu"
                >
                  <X className="w-5 h-5" strokeWidth={1.75} />
                </button>
              </div>

              <button
                onClick={() => {
                  setIsMobileOpen(false);
                  onOpenUpload();
                }}
                className="w-full flex items-center justify-center gap-2 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-sm py-2.5 px-4 rounded-md transition-colors"
              >
                <Plus className="w-4 h-4" strokeWidth={2} />
                Upload Receipt
              </button>

              {renderNavList(() => setIsMobileOpen(false))}
            </div>

            <div className="pt-4 mt-6 border-t border-navy-800">
              <div className="bg-navy-800/80 border border-white/10 rounded-md p-3">
                <div className="flex items-center justify-between text-xs mb-1">
                  <span className="font-semibold text-white">Free Plan</span>
                  <span className="text-slate-300 font-medium tabular-nums">20 / mo</span>
                </div>
                <p className="text-[11px] text-slate-400 mb-2.5">
                  Unlimited uploads & tax-ready exports on Pro.
                </p>
                <NavLink
                  to="/billing"
                  onClick={() => setIsMobileOpen(false)}
                  className="block text-center text-xs font-semibold text-white bg-brand-600 hover:bg-brand-700 py-1.5 rounded-md transition-colors"
                >
                  Upgrade for ₹99/mo
                </NavLink>
              </div>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
