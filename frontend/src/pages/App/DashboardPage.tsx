import React, { useState, useEffect, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { Navbar } from '../../components/Navbar';
import { Sidebar } from '../../components/Sidebar';
import { MobileNav } from '../../components/MobileNav';
import { UploadModal } from '../../components/UploadModal';
import { Badge } from '../../components/Badge';
import { reportApi, receiptApi, alertApi, gamificationApi } from '../../services/api';
import { MonthlyReport, Receipt, ExpenseAlert, Streak } from '../../types';
import {
  Plus, ArrowRight, Calendar, AlertTriangle, CheckCircle2,
  X, FileText, ChevronRight
} from 'lucide-react';
import { ResponsiveContainer, BarChart, Bar, XAxis, YAxis, Tooltip, Legend, CartesianGrid } from 'recharts';
import { getCurrentYearMonth, getRecentMonths, formatMonthLabel } from '../../utils/dateUtils';

const CATEGORY_BAR_COLORS = ['#14283F', '#087F5B', '#B18A48', '#2457A7', '#64748B', '#8492A6'];

const formatINR = (val?: number | null) =>
  `₹${Number(val ?? 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

const getMonthDateRange = (ym: string) => {
  const [y, m] = ym.split('-').map(Number);
  if (!y || !m) return ym;
  const start = new Date(y, m - 1, 1);
  const end = new Date(y, m, 0);
  const fmt = (d: Date) => d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });
  return `${fmt(start)} – ${fmt(end)}`;
};

const formatTableDate = (dateStr?: string) => {
  if (!dateStr) return '—';
  const [y, m, d] = dateStr.split('-').map(Number);
  if (!y || !m || !d) return dateStr;
  return new Date(y, m - 1, d).toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
};

const getIsBusiness = (r: Receipt) =>
  typeof r.isBusiness === 'boolean' ? r.isBusiness : Boolean((r as any).business ?? true);

export const DashboardPage: React.FC = () => {
  const [report, setReport] = useState<MonthlyReport | null>(null);
  const [recentReceipts, setRecentReceipts] = useState<Receipt[]>([]);
  const [alerts, setAlerts] = useState<ExpenseAlert[]>([]);
  const [streak, setStreak] = useState<Streak | null>(null);
  const [reviewCount, setReviewCount] = useState<number>(0);
  const [selectedMonth, setSelectedMonth] = useState<string>(() => getCurrentYearMonth());
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isUploadOpen, setIsUploadOpen] = useState(false);
  const [mobileTxView, setMobileTxView] = useState<'date' | 'category'>('date');

  const currentYearMonth = getCurrentYearMonth();
  const monthsList = useMemo(() => getRecentMonths(12), []);

  const loadDashboardData = async (monthStr: string = selectedMonth) => {
    setIsLoading(true);
    setLoadError(null);
    try {
      const [reportRes, receiptsRes, reviewRes, alertsRes, streakRes] = await Promise.all([
        reportApi.getMonthlyReport(monthStr),
        receiptApi.getReceipts({ page: 0, size: 8 }),
        receiptApi.getReceipts({ status: 'NEEDS_REVIEW', page: 0, size: 1 }),
        alertApi.getAlerts(),
        gamificationApi.getStreaks(),
      ]);

      if (reportRes.data.success) setReport(reportRes.data.data);
      if (receiptsRes.data.success) setRecentReceipts(receiptsRes.data.data.content);
      if (reviewRes.data.success) setReviewCount(reviewRes.data.data.totalElements ?? 0);
      if (alertsRes.data.success) setAlerts(alertsRes.data.data);
      if (streakRes.data.success) setStreak(streakRes.data.data);
    } catch {
      setLoadError('Unable to load financial summary for this period.');
    } finally {
      setIsLoading(false);
    }
  };

  const handleDismissAlert = async (alertId: string) => {
    try {
      await alertApi.dismissAlert(alertId);
      setAlerts((prev) => prev.filter((a) => a.id !== alertId));
    } catch {}
  };

  useEffect(() => {
    loadDashboardData(selectedMonth);
  }, [selectedMonth]);

  const sortedCategories = useMemo(() => {
    const list = report?.categoryBreakdown;
    if (!list || list.length === 0) return [];
    return [...list].sort((a, b) => b.amount - a.amount);
  }, [report]);

  const largestCategory = sortedCategories[0] ?? null;

  const totalExpenses = report?.totalExpenses ?? 0;
  const businessExpenses = report?.businessExpenses ?? 0;
  const personalExpenses = report?.personalExpenses ?? 0;
  const businessShare = totalExpenses > 0 ? ((businessExpenses / totalExpenses) * 100).toFixed(1) : '0.0';
  const personalShare = totalExpenses > 0 ? ((personalExpenses / totalExpenses) * 100).toFixed(1) : '0.0';

  // Genuine MoM comparison only when previous month actually has recorded spend
  const momDelta = useMemo(() => {
    const trend = report?.monthlyTrend;
    if (!trend || trend.length < 2) return null;
    const prev = trend[trend.length - 2]?.amount ?? 0;
    const curr = trend[trend.length - 1]?.amount ?? 0;
    if (prev <= 0) return null;
    const pct = ((curr - prev) / prev) * 100;
    return { pct, prev, label: trend[trend.length - 2]?.dateOrMonth || 'previous month' };
  }, [report]);

  const uncategorizedCount = useMemo(() => {
    return recentReceipts.filter((r) => !r.categoryName || r.categoryName === 'Other Expenses' || r.categoryName === 'Other').length;
  }, [recentReceipts]);

  const attentionItems = useMemo(() => {
    const items: Array<{ label: string; detail: string; count: number; to: string; tone: 'warning' | 'neutral' }> = [];
    if (reviewCount > 0) {
      items.push({
        label: 'Receipts requiring review',
        detail: 'Verify flagged amounts, dates, or vendor details before finalizing.',
        count: reviewCount,
        to: '/receipts?status=NEEDS_REVIEW',
        tone: 'warning',
      });
    }
    if (uncategorizedCount > 0) {
      items.push({
        label: 'Expenses in Other / uncategorized',
        detail: 'Assign specific categories for accurate tax and accounting reports.',
        count: uncategorizedCount,
        to: '/categories',
        tone: 'neutral',
      });
    }
    return items;
  }, [reviewCount, uncategorizedCount]);

  return (
    <div className="min-h-screen bg-[#F5F7FA] flex">
      <Sidebar onOpenUpload={() => setIsUploadOpen(true)} />

      <div className="flex-1 flex flex-col min-w-0">
        <Navbar />

        <main className="flex-1 px-4 sm:px-6 lg:px-8 py-4 sm:py-6 space-y-5 sm:space-y-6 pb-28 lg:pb-10 max-w-[1360px] w-full">
          {/* MOBILE-FIRST APP OVERVIEW (matches native phone app samples, zero desktop squeezing!) */}
          <div className="mobile-shell-only lg:hidden space-y-4">
            {/* Compact Month Row */}
            <div className="flex items-center justify-between gap-2">
              <div className="min-w-0">
                <div className="text-[12px] text-[#64748B]">Accounting period</div>
                <div className="text-[15px] font-semibold text-[#172B4D] truncate">{formatMonthLabel(selectedMonth)}</div>
              </div>
              <div className="flex items-center gap-1.5 bg-white h-10 px-3 rounded-[6px] border border-[#DDE3EA] shrink-0">
                <Calendar className="w-4 h-4 text-[#64748B]" strokeWidth={1.6} />
                <select
                  aria-label="Select month"
                  value={monthsList.some((m) => m.value === selectedMonth) ? selectedMonth : ''}
                  onChange={(e) => { if (e.target.value) setSelectedMonth(e.target.value); }}
                  className="bg-transparent text-[13px] font-medium text-[#172B4D] focus:outline-none"
                >
                  {!monthsList.some((m) => m.value === selectedMonth) && (
                    <option value="">{formatMonthLabel(selectedMonth)}</option>
                  )}
                  {monthsList.map((m) => (
                    <option key={m.value} value={m.value}>{m.label}</option>
                  ))}
                </select>
              </div>
            </div>

            {/* Hero Mobile Financial Summary Card (Midnight Navy — inspired by samples 1 & 3) */}
            <div className="bg-[#14283F] rounded-[8px] p-5 text-white space-y-4 border border-[#0D1D2F]">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <div className="text-[12px] text-slate-300 font-medium">Total expenses</div>
                  <div className="mt-1 text-[30px] leading-tight font-semibold tracking-[-0.02em] tabular-nums">
                    {formatINR(totalExpenses)}
                  </div>
                </div>
                {momDelta && (
                  <span
                    className={`px-2 py-1 rounded text-[11px] font-semibold tabular-nums shrink-0 border ${
                      momDelta.pct > 0
                        ? 'bg-rose-500/25 border-rose-300/35 text-rose-100'
                        : 'bg-emerald-500/25 border-emerald-300/35 text-emerald-100'
                    }`}
                  >
                    {momDelta.pct > 0 ? '+' : ''}{momDelta.pct.toFixed(1)}%
                  </span>
                )}
              </div>

              <div className="grid grid-cols-2 gap-3 pt-3 border-t border-white/10">
                <div className="bg-[#1C3552] rounded-[6px] p-3">
                  <div className="text-[11px] text-slate-300">Business</div>
                  <div className="text-[16px] font-semibold text-white tabular-nums mt-0.5">
                    {formatINR(businessExpenses)}
                  </div>
                  <div className="text-[10px] text-slate-400 tabular-nums mt-0.5">{businessShare}% of spend</div>
                </div>
                <div className="bg-[#1C3552] rounded-[6px] p-3">
                  <div className="text-[11px] text-slate-300">Personal</div>
                  <div className="text-[16px] font-semibold text-white tabular-nums mt-0.5">
                    {formatINR(personalExpenses)}
                  </div>
                  <div className="text-[10px] text-slate-400 tabular-nums mt-0.5">{personalShare}% of spend</div>
                </div>
              </div>

              <div className="flex items-center justify-between text-[12px] pt-1 text-slate-300">
                <span>Largest category</span>
                <span className="font-medium text-white truncate max-w-[60%]">
                  {largestCategory ? `${largestCategory.categoryName} (${Number(largestCategory.percentage).toFixed(1)}%)` : 'None'}
                </span>
              </div>
            </div>

            {/* Segmented Toggle: By Date / By Category */}
            <div className="grid grid-cols-2 p-1 bg-[#E8EDF2] rounded-[6px] text-[13px] font-medium" role="tablist" aria-label="Mobile summary view">
              <button
                type="button"
                role="tab"
                aria-selected={mobileTxView === 'date'}
                onClick={() => setMobileTxView('date')}
                className={`min-h-[38px] rounded-[5px] transition-colors ${
                  mobileTxView === 'date' ? 'bg-[#14283F] text-white' : 'text-[#64748B]'
                }`}
              >
                By date
              </button>
              <button
                type="button"
                role="tab"
                aria-selected={mobileTxView === 'category'}
                onClick={() => setMobileTxView('category')}
                className={`min-h-[38px] rounded-[5px] transition-colors ${
                  mobileTxView === 'category' ? 'bg-[#14283F] text-white' : 'text-[#64748B]'
                }`}
              >
                By category
              </button>
            </div>

            {/* Immediate inline breakdown panel when 'By category' is selected */}
            {mobileTxView === 'category' && (
              <div className="bg-white border border-[#DDE3EA] rounded-[6px] p-4 space-y-3" data-testid="mobile-category-panel">
                <div className="flex items-center justify-between">
                  <h2 className="text-[14px] font-semibold text-[#172B4D]">Spending by category</h2>
                  <Link to="/reports" className="text-[12px] font-medium text-[#087F5B]">Full report</Link>
                </div>
                {sortedCategories.length === 0 ? (
                  <p className="text-[12px] text-[#64748B]">No categorized expenses in this period.</p>
                ) : (
                  <div className="space-y-3">
                    {sortedCategories.map((cat, idx) => (
                      <div key={cat.categoryId || cat.categoryName} className="space-y-1">
                        <div className="flex items-center justify-between gap-2 text-[13px]">
                          <span className="font-medium text-[#172B4D] truncate">{cat.categoryName}</span>
                          <span className="tabular-nums font-semibold text-[#172B4D] shrink-0">
                            {formatINR(cat.amount)}
                          </span>
                        </div>
                        <div className="flex items-center gap-2">
                          <div className="flex-1 h-2 bg-[#E8EDF2] rounded-sm overflow-hidden">
                            <div
                              className="h-full rounded-sm"
                              style={{
                                width: `${Math.max(4, Math.min(100, Number(cat.percentage)))}%`,
                                backgroundColor: CATEGORY_BAR_COLORS[idx % CATEGORY_BAR_COLORS.length],
                              }}
                            />
                          </div>
                          <span className="text-[11px] text-[#64748B] tabular-nums w-11 text-right shrink-0">
                            {Number(cat.percentage).toFixed(1)}%
                          </span>
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            )}
          </div>

          {/* Section A: Desktop Page Header (hidden on smartphone) */}
          <div className="desktop-shell-only hidden lg:flex flex-row items-center justify-between gap-4">
            <div className="flex items-baseline gap-3 flex-wrap">
              <h1 className="text-[26px] leading-tight font-semibold text-[#172B4D] tracking-[-0.015em]">
                Expense overview
              </h1>
              <span className="text-[13px] text-[#64748B] font-normal tabular-nums">
                {getMonthDateRange(selectedMonth)}
              </span>
            </div>

            <div className="flex items-center gap-2.5 flex-wrap">
              <div className="flex items-center gap-1.5 bg-white h-9 px-3 rounded-[6px] border border-[#DDE3EA]">
                <Calendar className="w-4 h-4 text-[#64748B]" strokeWidth={1.6} />
                <select
                  aria-label="Accounting period"
                  value={monthsList.some((m) => m.value === selectedMonth) ? selectedMonth : ''}
                  onChange={(e) => { if (e.target.value) setSelectedMonth(e.target.value); }}
                  className="bg-transparent text-[13px] font-medium text-[#172B4D] focus:outline-none cursor-pointer pr-1"
                >
                  {!monthsList.some((m) => m.value === selectedMonth) && (
                    <option value="">{formatMonthLabel(selectedMonth)}</option>
                  )}
                  {monthsList.map((m) => (
                    <option key={m.value} value={m.value}>{m.label}</option>
                  ))}
                </select>
              </div>

              <label className="hidden sm:flex items-center gap-1.5 bg-white h-9 px-3 rounded-[6px] border border-[#DDE3EA] text-[13px] text-[#64748B] hover:border-[#14283F] cursor-pointer transition-colors">
                <span>Custom</span>
                <input
                  type="month"
                  aria-label="Pick custom month"
                  value={selectedMonth}
                  max={currentYearMonth}
                  onChange={(e) => { if (e.target.value) setSelectedMonth(e.target.value); }}
                  className="sr-only"
                />
              </label>

              <button
                type="button"
                onClick={() => setIsUploadOpen(true)}
                className="inline-flex items-center gap-1.5 h-9 px-4 bg-[#087F5B] hover:bg-[#066649] text-white text-[13px] font-medium rounded-[6px] transition-colors"
              >
                <Plus className="w-4 h-4" strokeWidth={2} />
                Upload receipt
              </button>
            </div>
          </div>

          {loadError && (
            <div className="px-4 py-3 bg-[#FDF0EF] border border-[#F3C6C2] rounded-[6px] flex items-center justify-between text-[13px] text-[#B42318]">
              <span>{loadError}</span>
              <button
                type="button"
                onClick={() => loadDashboardData(selectedMonth)}
                className="font-medium underline"
              >
                Retry
              </button>
            </div>
          )}

          {/* Genuine Alerts */}
          {alerts.length > 0 && (
            <div className="space-y-2">
              {alerts.map((alert) => (
                <div
                  key={alert.id}
                  className={`px-4 py-3 rounded-[6px] border flex items-center justify-between gap-3 ${
                    alert.severity === 'CRITICAL'
                      ? 'bg-[#FDF0EF] border-[#F3C6C2] text-[#B42318]'
                      : alert.severity === 'WARNING'
                      ? 'bg-[#FDF6E7] border-[#F0D9A8] text-[#7A5111]'
                      : 'bg-white border-[#DDE3EA] text-[#172B4D]'
                  }`}
                >
                  <div className="flex items-start gap-2.5 text-[13px]">
                    <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" strokeWidth={1.6} />
                    <div>
                      <span className="font-medium">{alert.title}:</span>{' '}
                      <span className="opacity-90">{alert.message}</span>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => handleDismissAlert(alert.id)}
                    aria-label="Dismiss alert"
                    className="p-1 text-current opacity-60 hover:opacity-100 rounded"
                  >
                    <X className="w-4 h-4" strokeWidth={1.6} />
                  </button>
                </div>
              ))}
            </div>
          )}

          {/* Section B: Desktop Unified Financial Summary Strip */}
          <section aria-label="Financial summary" className="desktop-shell-only hidden lg:block bg-white border border-[#DDE3EA] rounded-[6px]">
            {isLoading && !report ? (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 divide-y sm:divide-y-0 lg:divide-x divide-[#E8EDF2]">
                {[0, 1, 2, 3].map((i) => (
                  <div key={i} className="p-6 space-y-2">
                    <div className="h-3 w-24 bg-[#E8EDF2] rounded animate-pulse" />
                    <div className="h-7 w-32 bg-[#E8EDF2] rounded animate-pulse" />
                  </div>
                ))}
              </div>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-12 divide-y sm:divide-y-0 lg:divide-x divide-[#E8EDF2]">
                {/* Primary Dominant Metric */}
                <div className="lg:col-span-4 p-6">
                  <div className="text-[12px] font-medium text-[#64748B]">
                    Total expenses
                  </div>
                  <div className="mt-1.5 text-[30px] leading-tight font-semibold text-[#172B4D] tabular-nums tracking-[-0.02em]">
                    {formatINR(totalExpenses)}
                  </div>
                  <div className="mt-2 text-[12px] text-[#64748B] tabular-nums">
                    {momDelta ? (
                      <span>
                        <span className={momDelta.pct > 0 ? 'text-[#B42318] font-medium' : 'text-[#16794A] font-medium'}>
                          {momDelta.pct > 0 ? '+' : ''}{momDelta.pct.toFixed(1)}%
                        </span>{' '}
                        vs {momDelta.label} ({formatINR(momDelta.prev)})
                      </span>
                    ) : (
                      <span>No prior period baseline recorded</span>
                    )}
                  </div>
                </div>

                {/* Business */}
                <div className="lg:col-span-3 p-6">
                  <div className="text-[12px] font-medium text-[#64748B]">Business expenses</div>
                  <div className="mt-1.5 text-[22px] leading-tight font-semibold text-[#172B4D] tabular-nums">
                    {formatINR(businessExpenses)}
                  </div>
                  <div className="mt-2 text-[12px] text-[#64748B] tabular-nums">
                    {businessShare}% of total spend
                  </div>
                </div>

                {/* Personal */}
                <div className="lg:col-span-2 p-6">
                  <div className="text-[12px] font-medium text-[#64748B]">Personal expenses</div>
                  <div className="mt-1.5 text-[22px] leading-tight font-semibold text-[#172B4D] tabular-nums">
                    {formatINR(personalExpenses)}
                  </div>
                  <div className="mt-2 text-[12px] text-[#64748B] tabular-nums">
                    {personalShare}% of total spend
                  </div>
                </div>

                {/* Largest Expense Category */}
                <div className="lg:col-span-3 p-6">
                  <div className="text-[12px] font-medium text-[#64748B]">Largest expense category</div>
                  <div className="mt-1.5 text-[18px] leading-snug font-semibold text-[#172B4D] truncate">
                    {largestCategory ? largestCategory.categoryName : 'None'}
                  </div>
                  <div className="mt-2 text-[12px] text-[#64748B] tabular-nums">
                    {largestCategory
                      ? `${formatINR(largestCategory.amount)} (${largestCategory.percentage}%)`
                      : 'No expenses in this period'}
                  </div>
                </div>
              </div>
            )}
          </section>

          {/* Section C: Items Requiring Attention */}
          <section aria-label="Items requiring attention" className="bg-white border border-[#DDE3EA] rounded-[6px] overflow-hidden">
            <div className="px-5 py-3.5 border-b border-[#E8EDF2] flex items-center justify-between gap-2">
              <h2 className="text-[15px] font-semibold text-[#172B4D]">Items requiring attention</h2>
              <span className="text-[12px] text-[#64748B] tabular-nums">
                {streak ? `${streak.totalReceiptsOrganized} receipts recorded` : ''}
              </span>
            </div>

            {attentionItems.length > 0 ? (
              <ul className="divide-y divide-[#E8EDF2]">
                {attentionItems.map((item) => (
                  <li key={item.label}>
                    <Link
                      to={item.to}
                      className="px-5 py-3 flex items-center justify-between gap-4 hover:bg-[#F8FAFC] transition-colors"
                    >
                      <div className="flex items-start gap-3 min-w-0">
                        <span
                          className={`mt-1.5 w-2 h-2 rounded-full shrink-0 ${
                            item.tone === 'warning' ? 'bg-[#B7791F]' : 'bg-[#64748B]'
                          }`}
                          aria-hidden="true"
                        />
                        <div className="min-w-0">
                          <div className="text-[13px] font-medium text-[#172B4D]">{item.label}</div>
                          <div className="text-[12px] text-[#64748B]">{item.detail}</div>
                        </div>
                      </div>
                      <div className="flex items-center gap-3 shrink-0">
                        <span className="text-[13px] font-semibold text-[#172B4D] tabular-nums">
                          {item.count}
                        </span>
                        <ChevronRight className="w-4 h-4 text-[#8492A6]" strokeWidth={1.6} />
                      </div>
                    </Link>
                  </li>
                ))}
              </ul>
            ) : (
              <div className="px-5 py-4 flex items-center justify-between gap-4 text-[13px]">
                <div className="flex items-center gap-2.5 text-[#16794A]">
                  <CheckCircle2 className="w-4 h-4 shrink-0" strokeWidth={1.6} />
                  <span>All recorded receipts for this period are verified and categorized.</span>
                </div>
                <Link to="/ca-review" className="text-[12px] font-medium text-[#172B4D] hover:text-[#087F5B] shrink-0">
                  Open CA checklist
                </Link>
              </div>
            )}
          </section>

          {/* Section D: Financial Analysis */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
            {/* Spending Trend (7 cols) */}
            <section className="lg:col-span-7 bg-white border border-[#DDE3EA] rounded-[6px] p-5 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-[15px] font-semibold text-[#172B4D]">Six-month spending trend</h2>
                <span className="text-[12px] text-[#64748B]">INR</span>
              </div>

              {report?.monthlyTrend && report.monthlyTrend.length > 0 ? (
                <div className="h-[240px] select-none">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={report.monthlyTrend} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
                      <CartesianGrid stroke="#E8EDF2" vertical={false} />
                      <XAxis
                        dataKey="dateOrMonth"
                        tick={{ fontSize: 12, fill: '#64748B' }}
                        axisLine={{ stroke: '#DDE3EA' }}
                        tickLine={false}
                      />
                      <YAxis
                        tick={{ fontSize: 12, fill: '#64748B' }}
                        axisLine={false}
                        tickLine={false}
                        width={56}
                        tickFormatter={(val) => (val >= 1000 ? `₹${(val / 1000).toFixed(0)}k` : `₹${val}`)}
                      />
                      <Tooltip
                        formatter={(value: any) => [formatINR(Number(value)), undefined]}
                        contentStyle={{
                          borderRadius: '6px',
                          border: '1px solid #DDE3EA',
                          boxShadow: 'none',
                          fontSize: '12px',
                          color: '#172B4D',
                        }}
                        cursor={{ fill: '#F5F7FA' }}
                      />
                      <Legend
                        verticalAlign="top"
                        align="right"
                        height={28}
                        iconType="square"
                        iconSize={10}
                        wrapperStyle={{ fontSize: '12px', color: '#64748B' }}
                      />
                      <Bar dataKey="businessAmount" name="Business" fill="#14283F" stackId="a" maxBarSize={36} />
                      <Bar dataKey="personalAmount" name="Personal" fill="#B18A48" stackId="a" maxBarSize={36} radius={[3, 3, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              ) : (
                <div className="h-[240px] flex items-center justify-center text-[13px] text-[#64748B]">
                  No historical trend data recorded yet.
                </div>
              )}
            </section>

            {/* Expense Breakdown (5 cols) — Smart horizontal bars (no pointless 100% donut!) */}
            <section className="lg:col-span-5 bg-white border border-[#DDE3EA] rounded-[6px] p-5 space-y-4">
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-[15px] font-semibold text-[#172B4D]">Expense breakdown</h2>
                <Link to="/reports" className="text-[12px] font-medium text-[#087F5B] hover:text-[#066649]">
                  View report
                </Link>
              </div>

              {sortedCategories.length > 0 ? (
                <div className="space-y-4 pt-1">
                  {sortedCategories.map((cat, idx) => (
                    <div key={cat.categoryId || cat.categoryName} className="space-y-1.5">
                      <div className="flex items-baseline justify-between gap-3 text-[13px]">
                        <span className="font-medium text-[#172B4D] truncate">{cat.categoryName}</span>
                        <div className="flex items-baseline gap-2 shrink-0 tabular-nums">
                          <span className="font-semibold text-[#172B4D]">{formatINR(cat.amount)}</span>
                          <span className="text-[12px] text-[#64748B] w-11 text-right">{cat.percentage}%</span>
                        </div>
                      </div>
                      <div className="w-full h-2 bg-[#E8EDF2] rounded-sm overflow-hidden">
                        <div
                          className="h-full rounded-sm"
                          style={{
                            width: `${Math.max(2, Math.min(100, cat.percentage))}%`,
                            backgroundColor: CATEGORY_BAR_COLORS[idx % CATEGORY_BAR_COLORS.length],
                          }}
                        />
                      </div>
                      <div className="text-[11px] text-[#8492A6] tabular-nums">
                        {cat.count} {cat.count === 1 ? 'transaction' : 'transactions'}
                      </div>
                    </div>
                  ))}
                </div>
              ) : (
                <div className="h-[220px] flex flex-col items-center justify-center text-center space-y-2">
                  <p className="text-[13px] text-[#64748B]">No expenses recorded for this period.</p>
                </div>
              )}
            </section>
          </div>

          {/* Section E: Recent Transactions */}
          <section className={`bg-white border border-[#DDE3EA] rounded-[6px] overflow-hidden ${mobileTxView === 'category' ? 'desktop-shell-only hidden lg:block' : ''}`}>
            <div className="px-5 py-4 border-b border-[#E8EDF2] flex items-center justify-between gap-2">
              <h2 className="text-[15px] font-semibold text-[#172B4D]">Recent transactions</h2>
              <Link
                to="/receipts"
                className="inline-flex items-center gap-1 text-[13px] font-medium text-[#087F5B] hover:text-[#066649]"
              >
                View all transactions
                <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.75} />
              </Link>
            </div>

            {recentReceipts.length > 0 ? (
              <>
                {/* Mobile stacked transaction list (zero horizontal overflow!) */}
                <ul className="mobile-shell-only lg:hidden divide-y divide-[#E8EDF2]">
                  {recentReceipts.map((r) => {
                    const biz = getIsBusiness(r);
                    return (
                      <li key={r.id}>
                        <Link
                          to={`/receipts/${r.id}`}
                          className="block px-4 py-3.5 hover:bg-[#F8FAFC] active:bg-[#F1F5F9] transition-colors"
                        >
                          <div className="flex items-start justify-between gap-3">
                            <div className="min-w-0">
                              <div className="text-[14px] font-medium text-[#172B4D] truncate">
                                {r.vendorName || r.originalFilename}
                              </div>
                              <div className="text-[12px] text-[#64748B] mt-0.5 flex items-center gap-1.5 flex-wrap">
                                <span className="tabular-nums">{formatTableDate(r.receiptDate)}</span>
                                <span>·</span>
                                <span>{r.categoryName || 'Uncategorized'}</span>
                                <span>·</span>
                                <span>{biz ? 'Business' : 'Personal'}</span>
                              </div>
                            </div>
                            <div className="text-right shrink-0 space-y-1">
                              <div className="text-[14px] font-semibold text-[#172B4D] tabular-nums">
                                {formatINR(r.totalAmount)}
                              </div>
                              <Badge status={r.ocrStatus} />
                            </div>
                          </div>
                        </Link>
                      </li>
                    );
                  })}
                </ul>

                {/* Tablet/Desktop table */}
                <div className="desktop-shell-only hidden lg:block overflow-x-auto">
                  <table className="w-full text-left border-collapse">
                    <thead>
                      <tr className="bg-[#F8FAFC] border-b border-[#E8EDF2] text-[12px] font-medium text-[#64748B]">
                        <th className="py-2.5 px-5">Date</th>
                        <th className="py-2.5 px-4">Vendor</th>
                        <th className="py-2.5 px-4">Reference</th>
                        <th className="py-2.5 px-4">Category</th>
                        <th className="py-2.5 px-4">Classification</th>
                        <th className="py-2.5 px-4 text-right">Amount</th>
                        <th className="py-2.5 px-5">Status</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[#E8EDF2] text-[13px]">
                      {recentReceipts.map((r) => {
                        const biz = getIsBusiness(r);
                        return (
                          <tr key={r.id} className="h-[48px] hover:bg-[#F8FAFC] transition-colors">
                            <td className="px-5 text-[#64748B] whitespace-nowrap tabular-nums">
                              {formatTableDate(r.receiptDate)}
                            </td>
                            <td className="px-4 font-medium text-[#172B4D]">
                              <Link to={`/receipts/${r.id}`} className="hover:text-[#087F5B] hover:underline">
                                {r.vendorName || r.originalFilename}
                              </Link>
                            </td>
                            <td className="px-4 text-[#64748B] font-mono text-[12px] whitespace-nowrap">
                              {r.receiptNumber ? (
                                r.receiptNumber
                              ) : (
                                <span className="inline-flex items-center gap-1 text-[#8492A6]">
                                  <FileText className="w-3 h-3" strokeWidth={1.6} />
                                  {r.originalFilename.length > 18
                                    ? `${r.originalFilename.slice(0, 18)}…`
                                    : r.originalFilename}
                                </span>
                              )}
                            </td>
                            <td className="px-4 text-[#172B4D] whitespace-nowrap">
                              {r.categoryName || 'Uncategorized'}
                            </td>
                            <td className="px-4 text-[#64748B] whitespace-nowrap">
                              {biz ? 'Business' : 'Personal'}
                            </td>
                            <td className="px-4 text-right font-semibold text-[#172B4D] whitespace-nowrap tabular-nums">
                              {formatINR(r.totalAmount)}
                            </td>
                            <td className="px-5 whitespace-nowrap">
                              <Badge status={r.ocrStatus} />
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </>
            ) : (
              <div className="px-5 py-12 text-center space-y-3">
                <p className="text-[14px] font-medium text-[#172B4D]">No expenses recorded for this period.</p>
                <p className="text-[13px] text-[#64748B]">
                  Upload a receipt or invoice PDF to begin tracking expenses.
                </p>
                <div className="pt-1">
                  <button
                    type="button"
                    onClick={() => setIsUploadOpen(true)}
                    className="inline-flex items-center gap-1.5 px-4 py-2 bg-[#087F5B] hover:bg-[#066649] text-white text-[13px] font-medium rounded-[6px]"
                  >
                    <Plus className="w-4 h-4" strokeWidth={2} />
                    Upload receipt
                  </button>
                </div>
              </div>
            )}
          </section>

          {/* Section F: Low-priority secondary links */}
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 text-[13px]">
            <Link
              to="/intelligence"
              className="bg-white border border-[#DDE3EA] rounded-[6px] px-4 py-3.5 hover:border-[#14283F] transition-colors flex items-center justify-between"
            >
              <div>
                <div className="font-medium text-[#172B4D]">Expense analysis</div>
                <div className="text-[12px] text-[#64748B]">Month-over-month category changes</div>
              </div>
              <ChevronRight className="w-4 h-4 text-[#8492A6]" strokeWidth={1.6} />
            </Link>
            <Link
              to="/vendors"
              className="bg-white border border-[#DDE3EA] rounded-[6px] px-4 py-3.5 hover:border-[#14283F] transition-colors flex items-center justify-between"
            >
              <div>
                <div className="font-medium text-[#172B4D]">Vendors</div>
                <div className="text-[12px] text-[#64748B]">Spend totals and repeat merchants</div>
              </div>
              <ChevronRight className="w-4 h-4 text-[#8492A6]" strokeWidth={1.6} />
            </Link>
            <Link
              to="/ask"
              className="bg-white border border-[#DDE3EA] rounded-[6px] px-4 py-3.5 hover:border-[#14283F] transition-colors flex items-center justify-between"
            >
              <div>
                <div className="font-medium text-[#172B4D]">Ask Dhanvarya</div>
                <div className="text-[12px] text-[#64748B]">Query recorded expenses in plain English</div>
              </div>
              <ChevronRight className="w-4 h-4 text-[#8492A6]" strokeWidth={1.6} />
            </Link>
          </div>
        </main>
      </div>

      <MobileNav onOpenUpload={() => setIsUploadOpen(true)} />
      <UploadModal
        isOpen={isUploadOpen}
        onClose={() => setIsUploadOpen(false)}
        onSuccess={() => loadDashboardData(selectedMonth)}
      />
    </div>
  );
};
