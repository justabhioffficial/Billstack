import React, { useState, useEffect } from 'react';
import { NavLink } from 'react-router-dom';
import {
  LayoutDashboard, Receipt, BarChart3, Tags, CreditCard, Settings,
  ShieldAlert, Plus, TrendingUp, Store, FileCheck, Calculator,
  MessageSquare, Gift, X, PanelLeftClose, PanelLeftOpen, LogOut, LucideIcon
} from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';

interface SidebarProps {
  onOpenUpload: () => void;
}

interface NavItem {
  to: string;
  label: string;
  icon: LucideIcon;
}

export const Sidebar: React.FC<SidebarProps> = ({ onOpenUpload }) => {
  const { user, logout } = useAuth();
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(() => {
    try {
      return localStorage.getItem('dhanvarya_sidebar_collapsed') === 'true';
    } catch {
      return false;
    }
  });

  // Close mobile drawer on Escape key and lock background scrolling while open
  useEffect(() => {
    if (!isMobileOpen) return;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setIsMobileOpen(false);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = prevOverflow;
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [isMobileOpen]);

  useEffect(() => {
    const handleToggle = () => {
      const isForceMobile = document.documentElement.classList.contains('force-mobile-app');
      if (window.innerWidth >= 1024 && !isForceMobile) {
        setIsCollapsed((prev) => {
          const next = !prev;
          try {
            localStorage.setItem('dhanvarya_sidebar_collapsed', String(next));
          } catch {}
          return next;
        });
      } else {
        setIsMobileOpen((prev) => !prev);
      }
    };
    window.addEventListener('toggle-mobile-sidebar', handleToggle);
    return () => window.removeEventListener('toggle-mobile-sidebar', handleToggle);
  }, []);

  const workspaceItems: NavItem[] = [
    { to: '/dashboard', label: 'Overview', icon: LayoutDashboard },
    { to: '/receipts', label: 'Receipts & expenses', icon: Receipt },
    { to: '/intelligence', label: 'Expense analysis', icon: TrendingUp },
    { to: '/vendors', label: 'Vendors', icon: Store },
    { to: '/reports', label: 'Reports', icon: BarChart3 },
  ];

  const accountingItems: NavItem[] = [
    { to: '/monthly-review', label: 'Executive review', icon: FileCheck },
    { to: '/ca-review', label: 'CA checklist', icon: Calculator },
    { to: '/categories', label: 'Categories & rules', icon: Tags },
    { to: '/ask', label: 'Ask Dhanvarya', icon: MessageSquare },
  ];

  const preferenceItems: NavItem[] = [
    { to: '/billing', label: 'Billing & plans', icon: CreditCard },
    { to: '/settings', label: 'Settings', icon: Settings },
  ];

  const secondaryItems: NavItem[] = [
    { to: '/referrals', label: 'Refer & earn', icon: Gift },
  ];

  const adminItems: NavItem[] = user?.role === 'ADMIN'
    ? [
        { to: '/admin/founder-dashboard', label: 'Founder dashboard', icon: TrendingUp },
        { to: '/admin', label: 'System health', icon: ShieldAlert },
      ]
    : [];

  const renderSection = (title: string, items: NavItem[], collapsed: boolean, onItemClick?: () => void) => (
    <div className="space-y-0.5">
      {!collapsed && (
        <div className="px-3 pb-1 text-[11px] font-medium text-slate-400 tracking-wide">
          {title}
        </div>
      )}
      {items.map((item) => {
        const Icon = item.icon;
        return (
          <NavLink
            key={item.to}
            to={item.to}
            onClick={onItemClick}
            title={collapsed ? item.label : undefined}
            aria-label={item.label}
            className={({ isActive }) =>
              `relative flex items-center ${collapsed ? 'justify-center px-0' : 'gap-2.5 px-3'} py-2 rounded-[6px] text-[13px] font-medium transition-colors ${
                isActive
                  ? 'bg-[#1C3552] text-white'
                  : 'text-slate-300 hover:bg-[#19304B] hover:text-white'
              }`
            }
          >
            {({ isActive }) => (
              <>
                {isActive && (
                  <span
                    className="absolute left-0 top-1.5 bottom-1.5 w-[2px] bg-[#087F5B] rounded-r"
                    aria-hidden="true"
                  />
                )}
                <Icon className="w-[18px] h-[18px] shrink-0" strokeWidth={1.6} />
                {!collapsed && <span className="truncate">{item.label}</span>}
              </>
            )}
          </NavLink>
        );
      })}
    </div>
  );

  return (
    <>
      {/* Desktop Midnight Navy Sidebar */}
      <aside
        className={`desktop-shell-only hidden lg:flex flex-col sticky top-0 h-screen bg-[#14283F] border-r border-[#0D1D2F] justify-between shrink-0 transition-[width] duration-150 ${
          isCollapsed ? 'w-[68px]' : 'w-[236px]'
        }`}
      >
        <div className="flex flex-col min-h-0 flex-1 overflow-y-auto">
          {/* Brand Header */}
          <div className={`h-14 flex items-center border-b border-[#1E3654] shrink-0 ${isCollapsed ? 'justify-center px-2' : 'justify-between px-4'}`}>
            {!isCollapsed ? (
              <NavLink to="/dashboard" className="flex items-center gap-2 min-w-0">
                <div className="bg-white rounded-[4px] px-1.5 py-0.5 shrink-0">
                  <img src="/logo.png" alt="Dhanvarya" width={34} height={24} className="h-6 w-auto object-contain" />
                </div>
              </NavLink>
            ) : (
              <NavLink
                to="/dashboard"
                title="Dhanvarya"
                className="w-8 h-8 rounded-[6px] bg-white flex items-center justify-center overflow-hidden"
              >
                <span className="text-sm font-bold text-[#14283F]">D</span>
              </NavLink>
            )}
            {!isCollapsed && (
              <button
                type="button"
                onClick={() => {
                  setIsCollapsed(true);
                  try { localStorage.setItem('dhanvarya_sidebar_collapsed', 'true'); } catch {}
                }}
                title="Collapse sidebar"
                aria-label="Collapse sidebar"
                className="p-1 text-slate-400 hover:text-white rounded hover:bg-[#1C3552] transition-colors"
              >
                <PanelLeftClose className="w-4 h-4" strokeWidth={1.6} />
              </button>
            )}
          </div>

          <div className="p-3 space-y-5 flex-1">
            {/* Upload Receipt Action */}
            <button
              type="button"
              onClick={onOpenUpload}
              title={isCollapsed ? 'Upload receipt' : undefined}
              aria-label="Upload receipt"
              className={`w-full flex items-center justify-center gap-2 bg-[#087F5B] hover:bg-[#066649] text-white font-medium text-[13px] ${
                isCollapsed ? 'h-9 px-0' : 'py-2 px-3'
              } rounded-[6px] transition-colors`}
            >
              <Plus className="w-4 h-4 shrink-0" strokeWidth={2} />
              {!isCollapsed && <span>Upload receipt</span>}
            </button>

            <nav className="space-y-5" aria-label="Main navigation">
              {renderSection('Workspace', workspaceItems, isCollapsed)}
              {renderSection('Accounting', accountingItems, isCollapsed)}
              {renderSection('Preferences', preferenceItems, isCollapsed)}
              {adminItems.length > 0 && renderSection('Administration', adminItems, isCollapsed)}
            </nav>
          </div>
        </div>

        {/* Lower Secondary Area */}
        <div className="p-3 border-t border-[#1E3654] space-y-2 shrink-0">
          {renderSection('More', secondaryItems, isCollapsed)}
          {isCollapsed && (
            <button
              type="button"
              onClick={() => {
                setIsCollapsed(false);
                try { localStorage.setItem('dhanvarya_sidebar_collapsed', 'false'); } catch {}
              }}
              title="Expand sidebar"
              aria-label="Expand sidebar"
              className="w-full flex items-center justify-center py-2 text-slate-400 hover:text-white hover:bg-[#1C3552] rounded-[6px] transition-colors"
            >
              <PanelLeftOpen className="w-4 h-4" strokeWidth={1.6} />
            </button>
          )}
          {!isCollapsed && (
            <div className="px-3 py-2 rounded-[6px] bg-[#19304B] border border-[#244164] flex items-center justify-between text-[11px]">
              <span className="text-slate-300 font-medium">Free plan</span>
              <NavLink to="/billing" className="text-[#8CE0C0] hover:text-white font-medium">
                Manage
              </NavLink>
            </div>
          )}
        </div>
      </aside>

      {/* Mobile Drawer */}
      {isMobileOpen && (
        <div className="mobile-shell-flex fixed inset-0 z-50 lg:hidden flex">
          <div
            className="fixed inset-0 bg-[#0D1D2F]/60"
            onClick={() => setIsMobileOpen(false)}
          />
          <div className="relative flex-1 max-w-[260px] w-full bg-[#14283F] flex flex-col justify-between z-10 h-full overflow-y-auto border-r border-[#0D1D2F]">
            <div>
              <div className="h-14 px-4 flex items-center justify-between border-b border-[#1E3654]">
                <div className="bg-white rounded-[4px] px-1.5 py-0.5">
                  <img src="/logo.png" alt="Dhanvarya" width={34} height={24} className="h-6 w-auto object-contain" />
                </div>
                <button
                  type="button"
                  onClick={() => setIsMobileOpen(false)}
                  aria-label="Close navigation"
                  className="p-1.5 text-slate-300 hover:text-white hover:bg-[#1C3552] rounded-[6px]"
                >
                  <X className="w-5 h-5" strokeWidth={1.6} />
                </button>
              </div>

              <div className="p-3 space-y-5">
                <button
                  type="button"
                  onClick={() => {
                    setIsMobileOpen(false);
                    onOpenUpload();
                  }}
                  className="w-full flex items-center justify-center gap-2 bg-[#087F5B] hover:bg-[#066649] text-white font-medium text-[13px] py-2 px-3 rounded-[6px]"
                >
                  <Plus className="w-4 h-4" strokeWidth={2} />
                  Upload receipt
                </button>

                <nav className="space-y-5" aria-label="Mobile navigation">
                  {renderSection('Workspace', workspaceItems, false, () => setIsMobileOpen(false))}
                  {renderSection('Accounting', accountingItems, false, () => setIsMobileOpen(false))}
                  {renderSection('Preferences', preferenceItems, false, () => setIsMobileOpen(false))}
                  {renderSection('More', secondaryItems, false, () => setIsMobileOpen(false))}
                  {adminItems.length > 0 && renderSection('Administration', adminItems, false, () => setIsMobileOpen(false))}
                </nav>
              </div>
            </div>

            {/* Account Info & Logout inside Mobile Drawer */}
            <div className="p-3 border-t border-[#1E3654] space-y-2 pb-[max(1rem,env(safe-area-inset-bottom))]">
              {user && (
                <div className="px-3 py-2 rounded-[6px] bg-[#19304B] border border-[#244164]">
                  <div className="text-[13px] font-medium text-white truncate">{user.name}</div>
                  <div className="text-[11px] text-slate-300 truncate">{user.email}</div>
                </div>
              )}
              <button
                type="button"
                onClick={() => {
                  setIsMobileOpen(false);
                  logout();
                }}
                className="w-full min-h-[42px] px-3 rounded-[6px] text-[13px] font-medium text-rose-200 hover:bg-[#1C3552] hover:text-white flex items-center gap-2.5 transition-colors"
              >
                <LogOut className="w-4 h-4" strokeWidth={1.6} />
                Sign out
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
};
