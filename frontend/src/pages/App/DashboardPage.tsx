import React, { useState, useEffect, useMemo } from 'react';
import { Link } from 'react-router-dom';
import { Navbar } from '../../components/Navbar';
import { Sidebar } from '../../components/Sidebar';
import { MobileNav } from '../../components/MobileNav';
import { UploadModal } from '../../components/UploadModal';
import { Badge } from '../../components/Badge';
import { reportApi, receiptApi, alertApi, gamificationApi, intelligenceApi } from '../../services/api';
import { MonthlyReport, Receipt, ExpenseAlert, Streak, ExpenseHealth } from '../../types';
import {
  Briefcase, User as UserIcon, Receipt as ReceiptIcon, ArrowRight, Plus,
  PieChart as PieIcon, TrendingUp, Calendar, Clock, Sparkles, AlertTriangle,
  Flame, X, ChevronDown, Zap, Wallet, Award, FileText
} from 'lucide-react';
import { ResponsiveContainer, PieChart, Pie, Cell, BarChart, Bar, XAxis, YAxis, Tooltip, Legend, CartesianGrid } from 'recharts';
import { getCurrentYearMonth, getRecentMonths, formatMonthLabel, formatLiveDateTime } from '../../utils/dateUtils';

// Restrained executive chart palette: navy, muted green, gold, slate-blue, warm gray
const CHART_PALETTE = ['#1e3a5f', '#2e7d63', '#c59b43', '#4b6b8a', '#6f9c8c', '#8c9bae', '#b89f6b'];

const formatINR = (val?: number | null) =>
  `₹${Number(val ?? 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

const getMonthDateRangeLabel = (ym: string) => {
  const [y, m] = ym.split('-').map(Number);
  if (!y || !m) return ym;
  const start = new Date(y, m - 1, 1);
  const end = new Date(y, m, 0);
  const fmt = (d: Date) => d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
  return `${fmt(start)} – ${fmt(end)}`;
};

const formatDisplayDate = (dateStr?: string) => {
  if (!dateStr) return 'N/A';
  const [y, m, d] = dateStr.split('-').map(Number);
  if (!y || !m || !d) return dateStr;
  return new Date(y, m - 1, d).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
};

export const DashboardPage: React.FC = () => {
  const [report, setReport] = useState<MonthlyReport | null>(null);
  const [recentReceipts, setRecentReceipts] = useState<Receipt[]>([]);
  const [alerts, setAlerts] = useState<ExpenseAlert[]>([]);
  const [streak, setStreak] = useState<Streak | null>(null);
  const [health, setHealth] = useState<ExpenseHealth | null>(null);
  const [now, setNow] = useState<Date>(() => new Date());
  const [selectedMonth, setSelectedMonth] = useState<string>(() => getCurrentYearMonth());
  const [, setIsLoading] = useState(true);
  const [isUploadOpen, setIsUploadOpen] = useState(false);
  const [isShortcutsOpen, setIsShortcutsOpen] = useState(false);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  const currentYearMonth = getCurrentYearMonth(now);
  const monthsList = getRecentMonths(12, now);

  const loadDashboardData = async (monthStr: string = selectedMonth) => {
    setIsLoading(true);
    try {
      const [reportRes, receiptsRes, alertsRes, streakRes, healthRes] = await Promise.all([
        reportApi.getMonthlyReport(monthStr),
        receiptApi.getReceipts({ page: 0, size: 6 }),
        alertApi.getAlerts(),
        gamificationApi.getStreaks(),
        intelligenceApi.getExpenseHealth(),
      ]);

      if (reportRes.data.success) setReport(reportRes.data.data);
      if (receiptsRes.data.success) setRecentReceipts(receiptsRes.data.data.content);
      if (alertsRes.data.success) setAlerts(alertsRes.data.data);
      if (streakRes.data.success) setStreak(streakRes.data.data);
      if (healthRes.data.success) setHealth(healthRes.data.data);
    } catch (ignored) {}
    setIsLoading(false);
  };

  const handleDismissAlert = async (alertId: string) => {
    try {
      await alertApi.dismissAlert(alertId);
      setAlerts((prev) => prev.filter((a) => a.id !== alertId));
    } catch (e) {
      console.error('Failed to dismiss alert:', e);
    }
  };

  useEffect(() => {
    loadDashboardData(selectedMonth);
  }, [selectedMonth]);

  const topCategoryInfo = useMemo(() => {
    const list = report?.categoryBreakdown;
    if (!list || list.length === 0) return null;
    return [...list].sort((a, b) => b.amount - a.amount)[0];
  }, [report]);

  const healthScore = health?.score ?? 100;
  const healthBadgeClass =
    healthScore >= 75
      ? 'bg-emerald-50 text-emerald-800 border-emerald-200'
      : healthScore >= 50
      ? 'bg-gold-100 text-amber-900 border-amber-200'
      : 'bg-rose-50 text-rose-800 border-rose-200';
  const healthDotClass =
    healthScore >= 75 ? 'bg-emerald-600' : healthScore >= 50 ? 'bg-gold-500' : 'bg-rose-600';

  const getIsBusiness = (r: Receipt) =>
    typeof r.isBusiness === 'boolean' ? r.isBusiness : Boolean((r as any).business ?? true);

  return (
    <div className="min-h-screen bg-surface flex flex-col font-sans">
      <Navbar />

      <div className="flex-1 flex max-w-[1440px] w-full mx-auto">
        <Sidebar onOpenUpload={() => setIsUploadOpen(true)} />

        <main className="flex-1 p-4 sm:p-6 space-y-5 pb-20 md:pb-8 min-w-0">
          {/* Page Header */}
          <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
            <div>
              <div className="flex items-center gap-2.5 flex-wrap">
                <h1 className="text-2xl font-bold text-navy-heading tracking-tight">Expense Overview</h1>
                <span className="text-xs font-medium px-2 py-0.5 rounded-md bg-slate-200/70 text-navy-heading border border-slate-300/60">
                  {formatMonthLabel(selectedMonth)}
                </span>
              </div>
              <div className="text-xs text-slate-500 mt-1 space-y-0.5">
                <div className="flex items-center gap-1.5 tabular-nums">
                  <Clock className="w-3.5 h-3.5 text-slate-400" strokeWidth={1.75} />
                  <span>{formatLiveDateTime(now)}</span>
                </div>
                <p>Track, categorize, and analyze your business and personal expenses.</p>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2">
              {/* Month Dropdown */}
              <div className="flex items-center gap-1.5 bg-white px-2.5 py-1.5 rounded-md border border-slate-200">
                <Calendar className="w-3.5 h-3.5 text-slate-500" strokeWidth={1.75} />
                <select
                  aria-label="Select month"
                  value={monthsList.some((m) => m.value === selectedMonth) ? selectedMonth : ''}
                  onChange={(e) => {
                    if (e.target.value) setSelectedMonth(e.target.value);
                  }}
                  className="bg-transparent text-xs font-medium text-navy-heading focus:outline-none cursor-pointer pr-1"
                >
                  {!monthsList.some((m) => m.value === selectedMonth) && (
                    <option value="">{formatMonthLabel(selectedMonth)}</option>
                  )}
                  {monthsList.map((m) => (
                    <option key={m.value} value={m.value}>
                      {m.label}
                    </option>
                  ))}
                </select>
              </div>

              {/* Date Range Display / Native Month Picker Trigger */}
              <label className="hidden sm:flex items-center gap-2 bg-white px-3 py-1.5 rounded-md border border-slate-200 text-xs font-medium text-slate-700 cursor-pointer hover:bg-slate-50 transition-colors">
                <Calendar className="w-3.5 h-3.5 text-slate-400" strokeWidth={1.75} />
                <span className="tabular-nums">{getMonthDateRangeLabel(selectedMonth)}</span>
                <input
                  type="month"
                  aria-label="Pick any calendar month"
                  value={selectedMonth}
                  max={currentYearMonth}
                  onChange={(e) => {
                    if (e.target.value) setSelectedMonth(e.target.value);
                  }}
                  className="sr-only"
                />
              </label>

              {/* Primary Emerald Upload Button */}
              <button
                onClick={() => setIsUploadOpen(true)}
                className="inline-flex items-center justify-center gap-1.5 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-xs px-4 py-2 rounded-md transition-colors"
              >
                <Plus className="w-4 h-4" strokeWidth={2} />
                Upload Receipt
              </button>
            </div>
          </div>

          {/* Smart Spending Alerts */}
          {alerts && alerts.length > 0 && (
            <div className="space-y-2">
              {alerts.map((alert) => (
                <div
                  key={alert.id}
                  className={`px-4 py-3 rounded-lg border flex items-center justify-between ${
                    alert.severity === 'CRITICAL'
                      ? 'bg-rose-50 border-rose-200 text-rose-900'
                      : alert.severity === 'WARNING'
                      ? 'bg-gold-100 border-amber-200 text-amber-950'
                      : 'bg-white border-slate-200 text-navy-heading'
                  }`}
                >
                  <div className="flex items-center gap-3">
                    <AlertTriangle
                      className={`w-4 h-4 shrink-0 ${
                        alert.severity === 'CRITICAL'
                          ? 'text-rose-600'
                          : alert.severity === 'WARNING'
                          ? 'text-gold-600'
                          : 'text-navy-700'
                      }`}
                      strokeWidth={1.75}
                    />
                    <div>
                      <h4 className="font-semibold text-xs">{alert.title}</h4>
                      <p className="text-xs opacity-85">{alert.message}</p>
                    </div>
                  </div>
                  <button
                    onClick={() => handleDismissAlert(alert.id)}
                    className="p-1 rounded hover:bg-black/5 text-slate-500 hover:text-slate-800 transition-colors"
                    title="Dismiss Alert"
                  >
                    <X className="w-4 h-4" strokeWidth={1.75} />
                  </button>
                </div>
              ))}
            </div>
          )}

          {/* Quick Actions & Tracking Intelligence */}
          <div className="bg-white rounded-lg border border-slate-200 overflow-hidden">
            <button
              type="button"
              onClick={() => setIsShortcutsOpen(!isShortcutsOpen)}
              className="w-full px-4 py-3.5 flex items-center justify-between hover:bg-slate-50/70 transition-colors text-left focus:outline-none cursor-pointer"
            >
              <div className="flex items-center gap-3 min-w-0">
                <div className="p-2 bg-slate-100 text-navy-700 rounded-md border border-slate-200/80 shrink-0">
                  <Zap className="w-4 h-4" strokeWidth={1.75} />
                </div>
                <div className="min-w-0">
                  <div className="flex items-center gap-2 flex-wrap">
                    <h3 className="font-semibold text-navy-heading text-sm">Quick Actions & Tracking Intelligence</h3>
                    <span className="px-2 py-0.5 bg-slate-100 text-slate-600 font-medium text-[11px] rounded border border-slate-200">
                      3 insights
                    </span>
                  </div>
                  <p className="text-xs text-slate-500 mt-0.5 truncate">
                    Automatic categorization, spend insights, and natural language search.
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-3 shrink-0">
                <span className={`hidden sm:inline-flex items-center gap-1.5 text-xs font-semibold px-2.5 py-1 rounded-md border tabular-nums ${healthBadgeClass}`}>
                  <span className={`w-1.5 h-1.5 rounded-full ${healthDotClass}`} />
                  Health Score: {healthScore}/100
                </span>
                <ChevronDown
                  className={`w-4 h-4 text-slate-400 transition-transform duration-200 ${isShortcutsOpen ? 'rotate-180' : ''}`}
                  strokeWidth={1.75}
                />
              </div>
            </button>

            {isShortcutsOpen && (
              <div className="grid grid-cols-1 md:grid-cols-3 gap-3 p-4 pt-3 border-t border-slate-100">
                {/* Card 1: Streak */}
                <div className="bg-surface p-3.5 rounded-md border border-slate-200 flex items-center justify-between gap-3">
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="p-2 bg-gold-100 text-gold-600 rounded-md border border-amber-200/70 shrink-0">
                      <Flame className="w-4 h-4" strokeWidth={1.75} />
                    </div>
                    <div className="min-w-0">
                      <div className="text-[10px] font-semibold text-slate-500 uppercase tracking-wider">Tracking Streak</div>
                      <div className="font-semibold text-xs text-navy-heading truncate">{streak?.label || 'Active User'}</div>
                    </div>
                  </div>
                  <div className="text-right shrink-0">
                    <span className="text-lg font-bold text-navy-heading tabular-nums">{streak?.totalReceiptsOrganized ?? 0}</span>
                    <div className="text-[10px] text-slate-500 font-medium">Organized</div>
                  </div>
                </div>

                {/* Card 2: Expense Intelligence */}
                <Link
                  to="/intelligence"
                  className="bg-surface p-3.5 rounded-md border border-slate-200 hover:border-navy-700 hover:bg-white transition-colors flex items-center justify-between gap-3 group"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="p-2 bg-white text-navy-700 rounded-md border border-slate-200 shrink-0">
                      <PieIcon className="w-4 h-4" strokeWidth={1.75} />
                    </div>
                    <div className="min-w-0">
                      <div className="font-semibold text-navy-heading text-xs">Where Did My Money Go?</div>
                      <div className="text-[11px] text-slate-500 tabular-nums">MoM shifts & Health ({healthScore}/100)</div>
                    </div>
                  </div>
                  <ArrowRight className="w-4 h-4 text-slate-400 group-hover:text-navy-heading shrink-0" strokeWidth={1.75} />
                </Link>

                {/* Card 3: Ask Dhanvarya */}
                <Link
                  to="/ask"
                  className="bg-surface p-3.5 rounded-md border border-slate-200 hover:border-navy-700 hover:bg-white transition-colors flex items-center justify-between gap-3 group"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <div className="p-2 bg-white text-navy-700 rounded-md border border-slate-200 shrink-0">
                      <Sparkles className="w-4 h-4" strokeWidth={1.75} />
                    </div>
                    <div className="min-w-0">
                      <div className="font-semibold text-navy-heading text-xs">Ask Dhanvarya</div>
                      <div className="text-[11px] text-slate-500">Natural language expense search</div>
                    </div>
                  </div>
                  <ArrowRight className="w-4 h-4 text-slate-400 group-hover:text-navy-heading shrink-0" strokeWidth={1.75} />
                </Link>
              </div>
            )}
          </div>

          {/* 4 KPI Summary Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            {/* Total Expenses */}
            <div className="bg-white p-4 rounded-lg border border-slate-200 space-y-3">
              <div className="flex items-center gap-2.5">
                <div className="p-2 bg-slate-100 text-navy-700 rounded-md border border-slate-200/70">
                  <Wallet className="w-4 h-4" strokeWidth={1.75} />
                </div>
                <div>
                  <div className="text-xs font-semibold text-navy-heading">Total Expenses</div>
                  <div className="text-[11px] text-slate-500">All spending in {formatMonthLabel(selectedMonth)}</div>
                </div>
              </div>
              <p className="text-2xl font-bold text-navy-heading tabular-nums tracking-tight">
                {formatINR(report?.totalExpenses)}
              </p>
            </div>

            {/* Business Expenses */}
            <div className="bg-white p-4 rounded-lg border border-slate-200 space-y-3">
              <div className="flex items-center gap-2.5">
                <div className="p-2 bg-emerald-50 text-emerald-700 rounded-md border border-emerald-200/70">
                  <Briefcase className="w-4 h-4" strokeWidth={1.75} />
                </div>
                <div>
                  <div className="text-xs font-semibold text-navy-heading">Business</div>
                  <div className="text-[11px] text-slate-500">Tax-deductible expenses</div>
                </div>
              </div>
              <p className="text-2xl font-bold text-navy-heading tabular-nums tracking-tight">
                {formatINR(report?.businessExpenses)}
              </p>
            </div>

            {/* Personal Expenses */}
            <div className="bg-white p-4 rounded-lg border border-slate-200 space-y-3">
              <div className="flex items-center gap-2.5">
                <div className="p-2 bg-slate-100 text-slate-600 rounded-md border border-slate-200/70">
                  <UserIcon className="w-4 h-4" strokeWidth={1.75} />
                </div>
                <div>
                  <div className="text-xs font-semibold text-navy-heading">Personal</div>
                  <div className="text-[11px] text-slate-500">Non-business spending</div>
                </div>
              </div>
              <p className="text-2xl font-bold text-navy-heading tabular-nums tracking-tight">
                {formatINR(report?.personalExpenses)}
              </p>
            </div>

            {/* Top Category */}
            <div className="bg-white p-4 rounded-lg border border-slate-200 space-y-3">
              <div className="flex items-center gap-2.5">
                <div className="p-2 bg-gold-100 text-gold-600 rounded-md border border-amber-200/70">
                  <Award className="w-4 h-4" strokeWidth={1.75} />
                </div>
                <div>
                  <div className="text-xs font-semibold text-navy-heading">Top Category</div>
                  <div className="text-[11px] text-slate-500">Highest spending area</div>
                </div>
              </div>
              <div>
                <p className="text-lg font-bold text-navy-heading truncate">
                  {report?.topCategoryName || 'None'}
                </p>
                {topCategoryInfo && (
                  <p className="text-[11px] text-slate-500 tabular-nums mt-0.5">
                    {formatINR(topCategoryInfo.amount)} ({topCategoryInfo.percentage}% of total)
                  </p>
                )}
              </div>
            </div>
          </div>

          {/* Charts Section */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            {/* Spending by Category */}
            <div className="bg-white p-5 rounded-lg border border-slate-200 space-y-4">
              <h3 className="font-semibold text-navy-heading text-sm flex items-center gap-2">
                <PieIcon className="w-4 h-4 text-navy-700" strokeWidth={1.75} />
                Spending by Category ({formatMonthLabel(selectedMonth)})
              </h3>
              {report?.categoryBreakdown && report.categoryBreakdown.length > 0 ? (
                <div className="flex flex-col sm:flex-row items-center justify-between gap-4 py-1">
                  <div className="relative h-56 w-full sm:w-[44%] flex items-center justify-center">
                    <ResponsiveContainer width="100%" height="100%">
                      <PieChart>
                        <Pie
                          data={report.categoryBreakdown}
                          dataKey="amount"
                          nameKey="categoryName"
                          cx="50%"
                          cy="50%"
                          innerRadius={56}
                          outerRadius={80}
                          paddingAngle={2}
                          stroke="#ffffff"
                          strokeWidth={2}
                        >
                          {report.categoryBreakdown.map((_, index) => (
                            <Cell key={`cell-${index}`} fill={CHART_PALETTE[index % CHART_PALETTE.length]} />
                          ))}
                        </Pie>
                        <Tooltip
                          formatter={(value: any) => [formatINR(Number(value)), 'Amount']}
                          contentStyle={{ borderRadius: '6px', border: '1px solid #e2e8f0', boxShadow: 'none', fontSize: '12px' }}
                        />
                      </PieChart>
                    </ResponsiveContainer>
                    {/* Center Total Label */}
                    <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none text-center px-2">
                      <span className="text-sm font-bold text-navy-heading tabular-nums">
                        {formatINR(report.totalExpenses)}
                      </span>
                      <span className="text-[10px] font-medium text-slate-500">Total Spend</span>
                    </div>
                  </div>

                  {/* Clean Full-Name Legend */}
                  <div className="w-full sm:w-[56%] space-y-2 max-h-56 overflow-y-auto pr-1">
                    {report.categoryBreakdown.map((cat, idx) => (
                      <div
                        key={idx}
                        className="flex flex-wrap items-center justify-between gap-x-2 gap-y-0.5 text-xs px-3 py-2 rounded-md bg-surface border border-slate-200/70"
                      >
                        <div className="flex items-center gap-2 min-w-0">
                          <span
                            className="w-2.5 h-2.5 rounded-full shrink-0"
                            style={{ backgroundColor: CHART_PALETTE[idx % CHART_PALETTE.length] }}
                          />
                          <span className="font-medium text-navy-heading">{cat.categoryName}</span>
                        </div>
                        <div className="text-right shrink-0 ml-auto tabular-nums">
                          <span className="font-semibold text-navy-heading">{formatINR(cat.amount)}</span>
                          <span className="text-[11px] text-slate-500 ml-1">({cat.percentage}%)</span>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              ) : (
                <div className="h-56 flex flex-col items-center justify-center text-slate-400 text-xs">
                  <p>No category data available for {formatMonthLabel(selectedMonth)}.</p>
                </div>
              )}
            </div>

            {/* 6-Month Spending Trend */}
            <div className="bg-white p-5 rounded-lg border border-slate-200 space-y-4">
              <h3 className="font-semibold text-navy-heading text-sm flex items-center gap-2">
                <TrendingUp className="w-4 h-4 text-navy-700" strokeWidth={1.75} />
                6-Month Spending Trend
              </h3>
              {report?.monthlyTrend && report.monthlyTrend.length > 0 ? (
                <div className="h-56 select-none">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={report.monthlyTrend} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
                      <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="#edf1f5" />
                      <XAxis dataKey="dateOrMonth" tick={{ fontSize: 11, fill: '#64748b' }} axisLine={{ stroke: '#e2e8f0' }} tickLine={false} />
                      <YAxis
                        tick={{ fontSize: 11, fill: '#64748b' }}
                        axisLine={false}
                        tickLine={false}
                        width={54}
                        tickFormatter={(val) => (val >= 1000 ? `₹${(val / 1000).toFixed(0)}k` : `₹${val}`)}
                      />
                      <Tooltip
                        formatter={(value: any) => [formatINR(Number(value)), undefined]}
                        contentStyle={{ borderRadius: '6px', border: '1px solid #e2e8f0', boxShadow: '0 2px 6px rgba(15,31,56,0.06)', fontSize: '12px' }}
                        cursor={{ fill: '#f1f5f9' }}
                      />
                      <Legend verticalAlign="top" align="right" height={28} iconType="square" iconSize={10} wrapperStyle={{ fontSize: 11, userSelect: 'none' }} />
                      <Bar dataKey="businessAmount" name="Business" fill="#1e3a5f" stackId="a" radius={[0, 0, 0, 0]} maxBarSize={38} />
                      <Bar dataKey="personalAmount" name="Personal" fill="#c59b43" stackId="a" radius={[4, 4, 0, 0]} maxBarSize={38} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              ) : (
                <div className="h-56 flex flex-col items-center justify-center text-slate-400 text-xs">
                  <p>No monthly trend data available yet.</p>
                </div>
              )}
            </div>
          </div>

          {/* Recent Receipts Table */}
          <div className="bg-white rounded-lg border border-slate-200 overflow-hidden">
            <div className="px-5 py-4 border-b border-slate-200 flex items-center justify-between gap-2">
              <div>
                <h3 className="font-semibold text-navy-heading text-sm flex items-center gap-2">
                  <ReceiptIcon className="w-4 h-4 text-navy-700" strokeWidth={1.75} />
                  Recent Receipts
                </h3>
                <p className="text-xs text-slate-500 mt-0.5">Your latest uploaded receipts and expenses.</p>
              </div>
              <Link to="/receipts" className="text-xs font-semibold text-brand-700 hover:text-brand-900 flex items-center gap-1 shrink-0">
                View All Receipts <ArrowRight className="w-3.5 h-3.5" strokeWidth={1.75} />
              </Link>
            </div>

            {recentReceipts.length > 0 ? (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs text-slate-700">
                  <thead className="bg-surface text-slate-500 font-semibold border-b border-slate-200">
                    <tr>
                      <th className="py-2.5 px-4">Receipt</th>
                      <th className="py-2.5 px-4">Date</th>
                      <th className="py-2.5 px-4">Merchant / Vendor</th>
                      <th className="py-2.5 px-4">Category</th>
                      <th className="py-2.5 px-4">Type</th>
                      <th className="py-2.5 px-4 text-right">Amount</th>
                      <th className="py-2.5 px-4">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {recentReceipts.map((r) => {
                      const biz = getIsBusiness(r);
                      return (
                        <tr key={r.id} className="hover:bg-surface/80 transition-colors">
                          <td className="py-3 px-4">
                            <Link
                              to={`/receipts/${r.id}`}
                              className="inline-flex items-center gap-2 text-slate-700 hover:text-navy-heading font-mono text-[11px] max-w-[180px] truncate"
                            >
                              <FileText className="w-3.5 h-3.5 text-slate-400 shrink-0" strokeWidth={1.75} />
                              <span className="truncate">{r.originalFilename}</span>
                            </Link>
                          </td>
                          <td className="py-3 px-4 text-slate-500 whitespace-nowrap tabular-nums">
                            {formatDisplayDate(r.receiptDate)}
                          </td>
                          <td className="py-3 px-4 font-semibold text-navy-heading">
                            <Link to={`/receipts/${r.id}`} className="hover:underline">
                              {r.vendorName || r.originalFilename}
                            </Link>
                          </td>
                          <td className="py-3 px-4">
                            <span className="inline-block px-2 py-0.5 rounded-md text-[11px] font-medium bg-slate-100 text-slate-700 border border-slate-200/80 whitespace-nowrap">
                              {r.categoryName || 'Other'}
                            </span>
                          </td>
                          <td className="py-3 px-4">
                            <span
                              className={`inline-block px-2 py-0.5 rounded-md text-[11px] font-medium border whitespace-nowrap ${
                                biz
                                  ? 'bg-emerald-50 text-emerald-800 border-emerald-200/80'
                                  : 'bg-slate-100 text-slate-600 border-slate-200'
                              }`}
                            >
                              {biz ? 'Business' : 'Personal'}
                            </span>
                          </td>
                          <td className="py-3 px-4 font-semibold text-navy-heading text-right whitespace-nowrap tabular-nums">
                            {formatINR(r.totalAmount)}
                          </td>
                          <td className="py-3 px-4 whitespace-nowrap">
                            <Badge status={r.ocrStatus} />
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            ) : (
              <div className="py-12 px-4 text-center space-y-3">
                <div className="p-3 bg-slate-100 rounded-lg w-fit mx-auto text-slate-400">
                  <ReceiptIcon className="w-7 h-7" strokeWidth={1.5} />
                </div>
                <h4 className="font-semibold text-navy-heading text-sm">You haven't uploaded any receipts yet.</h4>
                <p className="text-xs text-slate-500 max-w-sm mx-auto">
                  Upload your first receipt image or digital PDF to start organizing your monthly expenses.
                </p>
                <div className="flex justify-center pt-1">
                  <button
                    onClick={() => setIsUploadOpen(true)}
                    className="inline-flex items-center gap-1.5 px-4 py-2 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-xs rounded-md transition-colors"
                  >
                    <Plus className="w-4 h-4" strokeWidth={2} />
                    Upload receipt
                  </button>
                </div>
              </div>
            )}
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
