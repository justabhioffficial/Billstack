import React, { useState, useEffect } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { Navbar } from '../../components/Navbar';
import { Sidebar } from '../../components/Sidebar';
import { MobileNav } from '../../components/MobileNav';
import { UploadModal } from '../../components/UploadModal';
import { Badge } from '../../components/Badge';
import { receiptApi, categoryApi, exportApi, downloadBlobFile } from '../../services/api';
import { getCurrentDateString } from '../../utils/dateUtils';
import { Receipt, Category } from '../../types';
import { Search, Filter, Download, Plus, ChevronLeft, ChevronRight, FileSpreadsheet, Trash2 } from 'lucide-react';

export const ReceiptsPage: React.FC = () => {
  const [searchParams] = useSearchParams();
  const initialQuery = searchParams.get('search') || '';
  const [receipts, setReceipts] = useState<Receipt[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(1);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState(initialQuery);
  const [selectedCategory, setSelectedCategory] = useState('');
  const [selectedStatus, setSelectedStatus] = useState('');
  const [isBusinessFilter, setIsBusinessFilter] = useState<string>('all');
  const [isLoading, setIsLoading] = useState(true);
  const [isUploadOpen, setIsUploadOpen] = useState(false);

  const fetchReceipts = async () => {
    setIsLoading(true);
    try {
      const params: Record<string, any> = { page, size: 10 };
      if (search) params.search = search;
      if (selectedCategory) params.categoryId = selectedCategory;
      if (selectedStatus) params.status = selectedStatus;
      if (isBusinessFilter !== 'all') params.isBusiness = isBusinessFilter === 'business';

      const [res, catRes] = await Promise.all([
        receiptApi.getReceipts(params),
        categoryApi.getCategories()
      ]);

      if (res.data.success) {
        setReceipts(res.data.data.content);
        setTotalElements(res.data.data.totalElements);
        setTotalPages(res.data.data.totalPages);
      }
      if (catRes.data.success) {
        setCategories(catRes.data.data);
      }
    } catch (ignored) {}
    setIsLoading(false);
  };

  useEffect(() => {
    const q = searchParams.get('search') || '';
    if (q !== search) {
      setSearch(q);
      setPage(0);
    }
  }, [searchParams]);

  useEffect(() => {
    fetchReceipts();
  }, [page, selectedCategory, selectedStatus, isBusinessFilter, searchParams]);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setPage(0);
    fetchReceipts();
  };

  const handleDelete = async (id: string) => {
    if (!window.confirm('Are you sure you want to delete this receipt?')) return;
    try {
      await receiptApi.deleteReceipt(id);
      fetchReceipts();
    } catch (ignored) {}
  };

  const handleExportCsv = async () => {
    try {
      const res = await exportApi.downloadCsv();
      downloadBlobFile(res.data, `dhanvarya_expenses_${getCurrentDateString()}.csv`, 'text/csv');
    } catch (e) {
      console.error('CSV export failed:', e);
    }
  };

  const handleExportExcel = async () => {
    try {
      const res = await exportApi.downloadExcel();
      downloadBlobFile(res.data, `dhanvarya_expenses_${getCurrentDateString()}.xlsx`, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
    } catch (e) {
      console.error('Excel export failed:', e);
    }
  };

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col font-sans">
      <Navbar />

      <div className="flex-1 flex max-w-7xl w-full mx-auto">
        <Sidebar onOpenUpload={() => setIsUploadOpen(true)} />

        <main className="flex-1 p-4 sm:p-6 lg:p-8 space-y-6 pb-28 lg:pb-8">
          {/* Header */}
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div>
              <h1 className="text-2xl font-bold text-slate-900">Receipts & Expenses</h1>
              <p className="text-xs text-slate-500">Manage, review, and filter your uploaded receipts ({totalElements} total)</p>
            </div>

            <div className="flex items-center gap-2">
              <button
                onClick={handleExportCsv}
                className="inline-flex items-center gap-1.5 px-3 py-2 bg-white border border-slate-300 text-slate-700 font-semibold text-xs rounded-lg hover:bg-slate-50 transition-colors"
                title="Export CSV"
              >
                <Download className="w-3.5 h-3.5" />
                CSV
              </button>
              <button
                onClick={handleExportExcel}
                className="inline-flex items-center gap-1.5 px-3 py-2 bg-white border border-slate-300 text-slate-700 font-semibold text-xs rounded-lg hover:bg-slate-50 transition-colors"
                title="Export Excel"
              >
                <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-600" />
                Excel (.xlsx)
              </button>
              <button
                onClick={() => setIsUploadOpen(true)}
                className="inline-flex items-center gap-1.5 px-4 py-2 bg-brand-600 hover:bg-brand-700 text-white font-semibold text-xs rounded-lg shadow-sm transition-colors"
              >
                <Plus className="w-4 h-4" />
                Upload Receipt
              </button>
            </div>
          </div>

          {/* Search & Filter Bar (mobile stacked, full touch targets) */}
          <div className="bg-white p-3.5 sm:p-4 rounded-[6px] border border-[#DDE3EA] grid grid-cols-1 sm:grid-cols-2 lg:flex lg:items-center gap-2.5">
            {/* Search Input */}
            <form onSubmit={handleSearchSubmit} className="sm:col-span-2 lg:flex-1 relative">
              <Search className="w-4 h-4 text-[#8492A6] absolute left-3 top-1/2 -translate-y-1/2" strokeWidth={1.6} />
              <input
                type="search"
                inputMode="search"
                placeholder="Search vendor, amount, or receipt #"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                className="w-full min-h-[42px] lg:min-h-[38px] pl-9 pr-4 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] text-base sm:text-[13px] text-[#172B4D] focus:bg-white focus:outline-none focus:border-[#14283F]"
              />
            </form>

            {/* Category Filter */}
            <select
              aria-label="Filter by category"
              value={selectedCategory}
              onChange={(e) => { setSelectedCategory(e.target.value); setPage(0); }}
              className="w-full lg:w-auto min-h-[42px] lg:min-h-[38px] px-3 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] text-[13px] text-[#172B4D] focus:outline-none focus:border-[#14283F]"
            >
              <option value="">All categories</option>
              {categories.map((c) => (
                <option key={c.id} value={c.id}>{c.name}</option>
              ))}
            </select>

            {/* Business / Personal */}
            <select
              aria-label="Filter by classification"
              value={isBusinessFilter}
              onChange={(e) => { setIsBusinessFilter(e.target.value); setPage(0); }}
              className="w-full lg:w-auto min-h-[42px] lg:min-h-[38px] px-3 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] text-[13px] text-[#172B4D] focus:outline-none focus:border-[#14283F]"
            >
              <option value="all">All types</option>
              <option value="business">Business only</option>
              <option value="personal">Personal only</option>
            </select>

            {/* Status Filter */}
            <select
              aria-label="Filter by status"
              value={selectedStatus}
              onChange={(e) => { setSelectedStatus(e.target.value); setPage(0); }}
              className="w-full lg:w-auto min-h-[42px] lg:min-h-[38px] px-3 bg-[#F8FAFC] border border-[#DDE3EA] rounded-[6px] text-[13px] text-[#172B4D] focus:outline-none focus:border-[#14283F]"
            >
              <option value="">All statuses</option>
              <option value="COMPLETED">Verified</option>
              <option value="NEEDS_REVIEW">Needs review</option>
              <option value="PROCESSING">Processing</option>
              <option value="FAILED">Failed</option>
            </select>
          </div>

          {/* Receipts List (Mobile cards + Desktop table) */}
          <div className="bg-white rounded-[6px] border border-[#DDE3EA] overflow-hidden">
            {receipts.length > 0 ? (
              <>
                <ul className="mobile-shell-only lg:hidden divide-y divide-[#E8EDF2]">
                  {receipts.map((r) => {
                    const biz = typeof r.isBusiness === 'boolean' ? r.isBusiness : Boolean((r as any).business ?? true);
                    return (
                      <li key={r.id} className="p-4 space-y-2">
                        <div className="flex items-start justify-between gap-3">
                          <div className="min-w-0">
                            <Link to={`/receipts/${r.id}`} className="text-[14px] font-medium text-[#172B4D] block truncate">
                              {r.vendorName || r.originalFilename}
                            </Link>
                            <div className="text-[12px] text-[#64748B] mt-0.5 tabular-nums">
                              {r.receiptDate || '—'}{r.receiptNumber ? ` · #${r.receiptNumber}` : ''}
                            </div>
                          </div>
                          <div className="text-right shrink-0">
                            <div className="text-[14px] font-semibold text-[#172B4D] tabular-nums">
                              ₹{Number(r.totalAmount ?? 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                            </div>
                            {r.taxAmount ? (
                              <div className="text-[11px] text-[#8492A6] tabular-nums">
                                Tax ₹{Number(r.taxAmount).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                              </div>
                            ) : null}
                          </div>
                        </div>
                        <div className="flex items-center justify-between gap-2 pt-1">
                          <div className="flex items-center gap-2 flex-wrap">
                            <Badge status={r.ocrStatus} />
                            <span className="text-[11px] text-[#64748B]">{r.categoryName || 'Other'}</span>
                            <span className="text-[11px] text-[#64748B]">· {biz ? 'Business' : 'Personal'}</span>
                          </div>
                          <div className="flex items-center gap-1 shrink-0">
                            <Link
                              to={`/receipts/${r.id}`}
                              className="min-h-[36px] px-2.5 inline-flex items-center text-[12px] font-medium text-[#087F5B]"
                            >
                              Edit
                            </Link>
                            <button
                              type="button"
                              onClick={() => handleDelete(r.id)}
                              className="w-9 h-9 inline-flex items-center justify-center text-[#8492A6] hover:text-[#B42318] rounded-[6px]"
                              aria-label="Delete receipt"
                            >
                              <Trash2 className="w-4 h-4" strokeWidth={1.6} />
                            </button>
                          </div>
                        </div>
                      </li>
                    );
                  })}
                </ul>

                <div className="desktop-shell-only hidden lg:block overflow-x-auto">
                  <table className="w-full text-left text-[13px] text-[#172B4D]">
                    <thead className="bg-[#F8FAFC] text-[#64748B] text-[12px] font-medium border-b border-[#E8EDF2]">
                      <tr>
                        <th className="py-2.5 px-4">Vendor & reference</th>
                        <th className="py-2.5 px-4">Date</th>
                        <th className="py-2.5 px-4">Category</th>
                        <th className="py-2.5 px-4 text-right">Amount</th>
                        <th className="py-2.5 px-4">Type</th>
                        <th className="py-2.5 px-4">Status</th>
                        <th className="py-2.5 px-4 text-right">Actions</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[#E8EDF2]">
                      {receipts.map((r) => {
                        const biz = typeof r.isBusiness === 'boolean' ? r.isBusiness : Boolean((r as any).business ?? true);
                        return (
                          <tr key={r.id} className="h-[48px] hover:bg-[#F8FAFC] transition-colors">
                            <td className="py-2.5 px-4">
                              <Link to={`/receipts/${r.id}`} className="font-medium text-[#172B4D] hover:text-[#087F5B] block">
                                {r.vendorName || r.originalFilename}
                              </Link>
                              {r.receiptNumber && <span className="text-[11px] text-[#8492A6] font-mono">#{r.receiptNumber}</span>}
                            </td>
                            <td className="py-2.5 px-4 text-[#64748B] tabular-nums whitespace-nowrap">{r.receiptDate || '—'}</td>
                            <td className="py-2.5 px-4 whitespace-nowrap">{r.categoryName || 'Other'}</td>
                            <td className="py-2.5 px-4 font-semibold text-right tabular-nums whitespace-nowrap">
                              ₹{Number(r.totalAmount ?? 0).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                              {r.taxAmount ? (
                                <span className="block text-[11px] text-[#8492A6] font-normal">
                                  Tax: ₹{Number(r.taxAmount).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                                </span>
                              ) : null}
                            </td>
                            <td className="py-2.5 px-4 text-[#64748B] whitespace-nowrap">
                              {biz ? 'Business' : 'Personal'}
                            </td>
                            <td className="py-2.5 px-4 whitespace-nowrap">
                              <Badge status={r.ocrStatus} />
                            </td>
                            <td className="py-2.5 px-4 text-right whitespace-nowrap space-x-2">
                              <Link to={`/receipts/${r.id}`} className="text-[12px] font-medium text-[#087F5B] hover:underline">
                                Review / edit
                              </Link>
                              <button
                                onClick={() => handleDelete(r.id)}
                                className="text-[#8492A6] hover:text-[#B42318] p-1"
                                title="Delete receipt"
                              >
                                <Trash2 className="w-3.5 h-3.5" strokeWidth={1.6} />
                              </button>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              </>
            ) : (
              <div className="py-14 text-center text-[#64748B] text-[13px]">
                No receipts found matching your criteria.
              </div>
            )}

            {/* Pagination Controls */}
            {totalPages > 1 && (
              <div className="p-4 border-t border-slate-200 flex justify-between items-center bg-slate-50 text-xs text-slate-600">
                <span>Page {page + 1} of {totalPages}</span>
                <div className="flex items-center gap-2">
                  <button
                    disabled={page === 0}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="p-1.5 bg-white border border-slate-300 rounded hover:bg-slate-100 disabled:opacity-50"
                  >
                    <ChevronLeft className="w-4 h-4" />
                  </button>
                  <button
                    disabled={page >= totalPages - 1}
                    onClick={() => setPage((p) => p + 1)}
                    className="p-1.5 bg-white border border-slate-300 rounded hover:bg-slate-100 disabled:opacity-50"
                  >
                    <ChevronRight className="w-4 h-4" />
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
        onSuccess={fetchReceipts}
      />
    </div>
  );
};
