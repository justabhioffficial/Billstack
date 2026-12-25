import React, { useState, useEffect, useRef } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { LogOut, LayoutDashboard, Menu, Search, Bell, Settings, Gift, ChevronDown, Smartphone } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { AppDownloadModal } from './AppDownloadModal';

const ROUTE_BREADCRUMBS: Record<string, { section: string; label: string; mobileLabel?: string }> = {
  '/dashboard': { section: 'Workspace', label: 'Overview' },
  '/receipts': { section: 'Workspace', label: 'Receipts & expenses', mobileLabel: 'Receipts' },
  '/intelligence': { section: 'Workspace', label: 'Expense analysis', mobileLabel: 'Analysis' },
  '/vendors': { section: 'Workspace', label: 'Vendors' },
  '/reports': { section: 'Workspace', label: 'Reports' },
  '/monthly-review': { section: 'Accounting', label: 'Executive review', mobileLabel: 'Review' },
  '/ca-review': { section: 'Accounting', label: 'CA checklist', mobileLabel: 'Checklist' },
  '/categories': { section: 'Accounting', label: 'Categories & rules', mobileLabel: 'Categories' },
  '/ask': { section: 'Accounting', label: 'Ask Dhanvarya', mobileLabel: 'Ask' },
  '/billing': { section: 'Preferences', label: 'Billing & plans', mobileLabel: 'Billing' },
  '/settings': { section: 'Preferences', label: 'Settings' },
  '/referrals': { section: 'Account', label: 'Refer & earn', mobileLabel: 'Referrals' },
  '/admin': { section: 'Administration', label: 'System health', mobileLabel: 'Health' },
  '/admin/founder-dashboard': { section: 'Administration', label: 'Founder dashboard', mobileLabel: 'Founder' },
};

export const Navbar: React.FC = () => {
  const { user, isAuthenticated, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [isDownloadOpen, setIsDownloadOpen] = useState(false);
  const [isProfileOpen, setIsProfileOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const searchInputRef = useRef<HTMLInputElement>(null);
  const menuRef = useRef<HTMLDivElement>(null);

  const publicRoutes = ['/', '/pricing', '/about', '/faq', '/terms', '/privacy', '/login', '/register', '/forgot-password', '/tools/gst-calculator', '/tools/expense-calculator', '/tools/checklist'];
  const isAppRoute = !publicRoutes.includes(location.pathname);

  const breadcrumb = location.pathname.startsWith('/receipts/')
    ? { section: 'Workspace', label: 'Receipt details' }
    : ROUTE_BREADCRUMBS[location.pathname] || { section: 'Workspace', label: 'Overview' };

  useEffect(() => {
    if (!isAppRoute) return;
    const handleKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        searchInputRef.current?.focus();
      }
    };
    window.addEventListener('keydown', handleKey);
    return () => window.removeEventListener('keydown', handleKey);
  }, [isAppRoute]);

  useEffect(() => {
    const handleClickOutside = (e: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setIsProfileOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const q = searchTerm.trim();
    navigate(q ? `/receipts?search=${encodeURIComponent(q)}` : '/receipts');
  };

  return (
    <>
      <header className="sticky top-0 z-30 bg-white border-b border-[#DDE3EA] shrink-0 pt-[env(safe-area-inset-top)]">
        <div className={`${isAppRoute ? 'px-3 sm:px-6' : 'max-w-7xl mx-auto px-3 sm:px-6 lg:px-8'}`}>
          <div className={`flex justify-between items-center gap-4 ${isAppRoute ? 'h-14' : 'h-16'}`}>
            {/* Left */}
            {!isAppRoute ? (
              <div className="flex items-center gap-2 shrink-0">
                <Link to={isAuthenticated ? '/dashboard' : '/'} className="flex items-center gap-2">
                  <img src="/logo.png" alt="Dhanvarya" width={57} height={40} className="h-9 sm:h-10 w-auto object-contain" />
                </Link>
              </div>
            ) : (
              <div className="flex items-center gap-2 min-w-0">
                <button
                  type="button"
                  onClick={() => window.dispatchEvent(new CustomEvent('toggle-mobile-sidebar'))}
                  className="mobile-shell-flex w-10 h-10 -ml-1.5 flex items-center justify-center rounded-[6px] text-[#172B4D] hover:bg-[#F5F7FA] transition-colors lg:hidden shrink-0"
                  aria-label="Open menu"
                >
                  <Menu className="w-5 h-5" strokeWidth={1.75} />
                </button>
                <div className="mobile-shell-flex flex lg:hidden items-center gap-2 min-w-0">
                  <img src="/logo.png" alt="Dhanvarya" width={40} height={28} className="h-7 w-auto object-contain shrink-0" />
                  <span className="text-[14px] font-semibold text-[#172B4D] truncate">{breadcrumb.mobileLabel || breadcrumb.label}</span>
                </div>
                <nav aria-label="Breadcrumb" className="desktop-shell-only hidden lg:flex items-center gap-1.5 text-[13px] min-w-0">
                  <span className="text-[#8492A6]">{breadcrumb.section}</span>
                  <span className="text-[#CBD5E1]">/</span>
                  <span className="font-medium text-[#172B4D] truncate">{breadcrumb.label}</span>
                </nav>
              </div>
            )}

            {/* Center */}
            {!isAppRoute ? (
              <nav className="hidden md:flex items-center gap-8">
                <Link to="/#features" className="text-sm font-medium text-[#64748B] hover:text-[#172B4D] transition-colors">Features</Link>
                <Link to="/pricing" className="text-sm font-medium text-[#64748B] hover:text-[#172B4D] transition-colors">Pricing</Link>
                <Link to="/about" className="text-sm font-medium text-[#64748B] hover:text-[#172B4D] transition-colors">About</Link>
                <Link to="/faq" className="text-sm font-medium text-[#64748B] hover:text-[#172B4D] transition-colors">FAQ</Link>
              </nav>
            ) : (
              <form onSubmit={handleSearchSubmit} className="desktop-shell-only hidden lg:flex flex-1 max-w-md ml-auto mr-2">
                <div className="relative w-full">
                  <Search className="w-4 h-4 text-[#8492A6] absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" strokeWidth={1.6} />
                  <input
                    ref={searchInputRef}
                    type="text"
                    value={searchTerm}
                    onChange={(e) => setSearchTerm(e.target.value)}
                    placeholder="Search receipts, vendors, or categories"
                    aria-label="Search receipts, vendors, or categories"
                    className="w-full h-9 pl-9 pr-12 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] text-[13px] text-[#172B4D] placeholder:text-[#8492A6] focus:bg-white focus:outline-none focus:border-[#14283F] transition-colors"
                  />
                  <kbd className="absolute right-2.5 top-1/2 -translate-y-1/2 px-1.5 py-0.5 text-[10px] font-medium text-[#64748B] bg-white border border-[#DDE3EA] rounded">
                    ⌘K
                  </kbd>
                </div>
              </form>
            )}

            {/* Right */}
            <div className="flex items-center gap-1.5 sm:gap-2 shrink-0">
              {/* Compact Mobile App / APK Download Icon (hidden inside installed APK/standalone PWA) */}
              <button
                type="button"
                onClick={() => setIsDownloadOpen(true)}
                title="Download Android App / Install on Phone"
                aria-label="Download Android App"
                className="hide-in-installed-app inline-flex items-center justify-center w-8 h-8 rounded-[6px] border border-[#DDE3EA] bg-white text-[#14283F] hover:bg-[#F5F7FA] hover:border-[#14283F] transition-colors"
              >
                <Smartphone className="w-4 h-4" strokeWidth={1.7} />
              </button>

              {!isAuthenticated ? (
                <div className="flex items-center gap-1.5 sm:gap-2.5">
                  <Link to="/login" className="text-xs sm:text-sm font-medium text-[#172B4D] hover:text-[#087F5B] px-2 sm:px-3 py-1.5 whitespace-nowrap">
                    Sign in
                  </Link>
                  <Link
                    to="/register"
                    className="text-xs sm:text-sm font-medium text-white bg-[#087F5B] hover:bg-[#066649] px-2.5 sm:px-4 py-1.5 sm:py-2 rounded-[6px] transition-colors whitespace-nowrap"
                  >
                    <span className="sm:hidden">Sign up</span>
                    <span className="hidden sm:inline">Create account</span>
                  </Link>
                </div>
              ) : (
                <>
                  {!isAppRoute && (
                    <Link
                      to="/dashboard"
                      className="inline-flex items-center gap-2 px-3.5 py-1.5 text-[13px] font-medium text-white bg-[#087F5B] rounded-[6px] hover:bg-[#066649] transition-colors"
                    >
                      <LayoutDashboard className="w-4 h-4" strokeWidth={1.6} />
                      Open workspace
                    </Link>
                  )}

                  {isAppRoute && (
                    <Link
                      to="/intelligence"
                      title="Expense alerts"
                      aria-label="Expense alerts"
                      className="p-2 text-[#64748B] hover:text-[#172B4D] hover:bg-[#F5F7FA] rounded-[6px] transition-colors"
                    >
                      <Bell className="w-[18px] h-[18px]" strokeWidth={1.6} />
                    </Link>
                  )}

                  {/* Profile Dropdown */}
                  <div className="relative" ref={menuRef}>
                    <button
                      type="button"
                      onClick={() => setIsProfileOpen((v) => !v)}
                      aria-expanded={isProfileOpen}
                      className="flex items-center gap-2 pl-2 pr-1.5 py-1 rounded-[6px] hover:bg-[#F5F7FA] transition-colors"
                    >
                      <div className="w-7 h-7 rounded-[6px] bg-[#14283F] flex items-center justify-center text-white font-semibold text-xs">
                        {user?.name?.charAt(0).toUpperCase() || 'U'}
                      </div>
                      <span className="desktop-shell-only hidden lg:inline text-[13px] font-medium text-[#172B4D] max-w-[140px] truncate">
                        {user?.name}
                      </span>
                      <ChevronDown className="w-3.5 h-3.5 text-[#8492A6]" strokeWidth={1.6} />
                    </button>

                    {isProfileOpen && (
                      <div className="absolute right-0 mt-1.5 w-52 bg-white border border-[#DDE3EA] rounded-[6px] shadow-sm py-1 z-50">
                        <div className="px-3 py-2 border-b border-[#E8EDF2]">
                          <div className="text-[13px] font-medium text-[#172B4D] truncate">{user?.name}</div>
                          <div className="text-[11px] text-[#64748B] truncate">{user?.email}</div>
                        </div>
                        <Link
                          to="/settings"
                          onClick={() => setIsProfileOpen(false)}
                          className="flex items-center gap-2 px-3 py-2 text-[13px] text-[#172B4D] hover:bg-[#F8FAFC]"
                        >
                          <Settings className="w-4 h-4 text-[#64748B]" strokeWidth={1.6} />
                          Settings
                        </Link>
                        <Link
                          to="/referrals"
                          onClick={() => setIsProfileOpen(false)}
                          className="flex items-center gap-2 px-3 py-2 text-[13px] text-[#172B4D] hover:bg-[#F8FAFC]"
                        >
                          <Gift className="w-4 h-4 text-[#64748B]" strokeWidth={1.6} />
                          Refer & earn
                        </Link>
                        <button
                          type="button"
                          onClick={() => { setIsProfileOpen(false); setIsDownloadOpen(true); }}
                          className="w-full flex items-center gap-2 px-3 py-2 text-[13px] text-[#172B4D] hover:bg-[#F8FAFC] text-left"
                        >
                          Install desktop / mobile app
                        </button>
                        <div className="border-t border-[#E8EDF2] mt-1 pt-1">
                          <button
                            type="button"
                            onClick={() => { setIsProfileOpen(false); logout(); }}
                            className="w-full flex items-center gap-2 px-3 py-2 text-[13px] text-[#B42318] hover:bg-[#FDF0EF] text-left"
                          >
                            <LogOut className="w-4 h-4" strokeWidth={1.6} />
                            Sign out
                          </button>
                        </div>
                      </div>
                    )}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      </header>

      <AppDownloadModal
        isOpen={isDownloadOpen}
        onClose={() => setIsDownloadOpen(false)}
      />
    </>
  );
};
