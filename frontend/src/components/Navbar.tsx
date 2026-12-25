import React, { useState, useEffect, useRef } from 'react';
import { Link, useNavigate, useLocation } from 'react-router-dom';
import { LogOut, LayoutDashboard, Download, Menu, Search, Bell, ChevronDown } from 'lucide-react';
import { useAuth } from '../contexts/AuthContext';
import { AppDownloadModal } from './AppDownloadModal';

export const Navbar: React.FC = () => {
  const { user, isAuthenticated, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [isDownloadOpen, setIsDownloadOpen] = useState(false);
  const [searchTerm, setSearchTerm] = useState('');
  const searchInputRef = useRef<HTMLInputElement>(null);

  const publicRoutes = ['/', '/pricing', '/about', '/faq', '/terms', '/privacy', '/login', '/register', '/forgot-password'];
  const isAppRoute = !publicRoutes.includes(location.pathname);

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

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const q = searchTerm.trim();
    navigate(q ? `/receipts?search=${encodeURIComponent(q)}` : '/receipts');
  };

  return (
    <>
      <header className="sticky top-0 z-30 bg-white border-b border-slate-200">
        <div className="max-w-[1440px] mx-auto px-4 sm:px-6">
          <div className="flex justify-between h-16 items-center gap-4">
            {/* Left: Menu Toggle + Logo */}
            <div className="flex items-center gap-2.5 shrink-0">
              {isAppRoute && (
                <button
                  type="button"
                  onClick={() => window.dispatchEvent(new CustomEvent('toggle-mobile-sidebar'))}
                  className="p-2 rounded-md text-slate-600 hover:text-navy-heading hover:bg-slate-100 transition-colors"
                  title="Toggle Side Menu"
                  aria-label="Toggle Side Menu"
                >
                  <Menu className="w-5 h-5" strokeWidth={1.75} />
                </button>
              )}
              <Link to={isAuthenticated ? '/dashboard' : '/'} className="flex items-center gap-2">
                <img src="/logo.png" alt="Dhanvarya Logo" className="h-9 sm:h-10 w-auto object-contain" />
              </Link>
            </div>

            {/* Center: Public Links OR App Global Search */}
            {!isAppRoute ? (
              <nav className="hidden md:flex items-center gap-8">
                <Link to="/#features" className="text-sm font-medium text-slate-600 hover:text-navy-heading transition-colors">Features</Link>
                <Link to="/pricing" className="text-sm font-medium text-slate-600 hover:text-navy-heading transition-colors">Pricing</Link>
                <Link to="/about" className="text-sm font-medium text-slate-600 hover:text-navy-heading transition-colors">About</Link>
                <Link to="/faq" className="text-sm font-medium text-slate-600 hover:text-navy-heading transition-colors">FAQ</Link>
              </nav>
            ) : (
              <form onSubmit={handleSearchSubmit} className="hidden md:flex flex-1 max-w-md mx-auto">
                <div className="relative w-full">
                  <Search className="w-4 h-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none" strokeWidth={1.75} />
                  <input
                    ref={searchInputRef}
                    type="text"
                    value={searchTerm}
                    onChange={(e) => setSearchTerm(e.target.value)}
                    placeholder="Search receipts, expenses, vendors, or categories..."
                    className="w-full pl-9 pr-14 py-1.5 bg-surface border border-slate-200 rounded-md text-xs text-slate-800 placeholder:text-slate-400 focus:bg-white focus:outline-none focus:ring-1 focus:ring-navy-700 focus:border-navy-700 transition-colors"
                  />
                  <kbd className="absolute right-2.5 top-1/2 -translate-y-1/2 px-1.5 py-0.5 text-[10px] font-medium text-slate-500 bg-white border border-slate-200 rounded">
                    ⌘K
                  </kbd>
                </div>
              </form>
            )}

            {/* Right Actions */}
            <div className="flex items-center gap-2.5 shrink-0">
              <button
                type="button"
                onClick={() => setIsDownloadOpen(true)}
                className="inline-flex items-center gap-1.5 px-2.5 py-1.5 text-xs font-medium text-slate-700 bg-white border border-slate-200 hover:bg-slate-50 rounded-md transition-colors"
                title="Download Dhanvarya App for Mobile & Desktop"
              >
                <Download className="w-3.5 h-3.5 text-slate-500" strokeWidth={1.75} />
                <span className="hidden sm:inline">App</span>
              </button>

              {isAuthenticated ? (
                <div className="flex items-center gap-2.5">
                  {isAppRoute && (
                    <Link
                      to="/intelligence"
                      title="Expense Alerts & Insights"
                      className="p-2 text-slate-500 hover:text-navy-heading hover:bg-slate-100 rounded-md transition-colors"
                    >
                      <Bell className="w-4 h-4" strokeWidth={1.75} />
                    </Link>
                  )}
                  {!isAppRoute && (
                    <Link
                      to="/dashboard"
                      className="inline-flex items-center gap-2 px-3.5 py-2 text-sm font-medium text-white bg-brand-600 rounded-md hover:bg-brand-700 transition-colors"
                    >
                      <LayoutDashboard className="w-4 h-4" strokeWidth={1.75} />
                      Dashboard
                    </Link>
                  )}
                  <div className="flex items-center gap-2 pl-2.5 border-l border-slate-200">
                    <div className="w-8 h-8 rounded-full bg-navy-900 flex items-center justify-center text-white font-semibold text-xs">
                      {user?.name?.charAt(0).toUpperCase() || 'U'}
                    </div>
                    <span className="hidden sm:inline text-sm font-medium text-navy-heading max-w-[140px] truncate">{user?.name}</span>
                    <button
                      onClick={logout}
                      title="Logout"
                      aria-label="Logout"
                      className="p-1.5 text-slate-500 hover:text-rose-700 rounded-md hover:bg-slate-100 transition-colors"
                    >
                      <LogOut className="w-4 h-4" strokeWidth={1.75} />
                    </button>
                  </div>
                </div>
              ) : (
                <div className="flex items-center gap-2.5">
                  <Link to="/login" className="text-sm font-medium text-slate-700 hover:text-navy-heading px-3 py-2">
                    Log in
                  </Link>
                  <Link
                    to="/register"
                    className="text-sm font-medium text-white bg-brand-600 hover:bg-brand-700 px-4 py-2 rounded-md transition-colors"
                  >
                    Start Free
                  </Link>
                </div>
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
