import { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import { getTicketsApi } from '@/lib/api/tickets';
import type {
  TicketResponse,
  TicketPriority,
  TicketCategory,
} from '@/types/ticket.types';
import type { PageResponse } from '@/types/api.types';
import { StatusBadge } from '@/components/badges/StatusBadge';
import { PriorityBadge } from '@/components/badges/PriorityBadge';
import { CategoryBadge } from '@/components/badges/CategoryBadge';
import { Button } from '@/components/ui/Button';
import {
  Search,
  Filter,
  PlusCircle,
  ArrowUpDown,
  ArrowUp,
  ArrowDown,
  ArrowRight,
  RefreshCw,
  AlertCircle,
  Ticket as TicketIcon,
  ChevronLeft,
  ChevronRight,
  UserCheck,
  X,
} from 'lucide-react';
import { formatDistanceToNow, parseISO } from 'date-fns';

type SortField = 'createdAt' | 'updatedAt' | 'priority' | 'status';

function formatTicketTime(dateStr?: string | null): string {
  if (!dateStr) return '—';
  try {
    const parsed = parseISO(dateStr);
    if (Number.isNaN(parsed.getTime())) {
      return dateStr;
    }
    return formatDistanceToNow(parsed, { addSuffix: true });
  } catch {
    return dateStr;
  }
}

export function TicketListPage() {
  const { user } = useAuth();

  // Filter & Search states
  const [searchInput, setSearchInput] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [selectedStatus, setSelectedStatus] = useState<string>('');
  const [selectedPriority, setSelectedPriority] = useState<string>('');
  const [selectedCategory, setSelectedCategory] = useState<string>('');
  const [assignedAgentId, setAssignedAgentId] = useState<string>('');

  // Pagination & Sorting states
  const [page, setPage] = useState<number>(0);
  const [size, setSize] = useState<number>(10);
  const [sortBy, setSortBy] = useState<SortField>('createdAt');
  const [direction, setDirection] = useState<'asc' | 'desc'>('desc');

  // Query response state
  const [ticketData, setTicketData] = useState<PageResponse<TicketResponse> | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  // Request sequencing & unmount safety refs
  const requestSeqRef = useRef<number>(0);
  const isMountedRef = useRef<boolean>(true);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      requestSeqRef.current += 1;
    };
  }, []);

  // Debounce search input by 300ms; skip redundant timer on initial mount or matched reset
  const trimmedSearch = searchInput.trim();
  useEffect(() => {
    if (trimmedSearch === debouncedSearch) {
      return;
    }
    const handler = setTimeout(() => {
      setDebouncedSearch(trimmedSearch);
      setPage(0);
    }, 300);

    return () => clearTimeout(handler);
  }, [trimmedSearch, debouncedSearch]);

  // Fetch tickets with stale-response protection
  const fetchTickets = useCallback(async () => {
    const requestId = ++requestSeqRef.current;
    setIsLoading(true);
    setError(null);
    try {
      const data = await getTicketsApi({
        page,
        size,
        sortBy,
        direction,
        search: debouncedSearch || undefined,
        status: selectedStatus || undefined,
        priority: (selectedPriority as TicketPriority) || undefined,
        category: (selectedCategory as TicketCategory) || undefined,
        assignedAgentId:
          user?.role === 'ADMIN' && assignedAgentId ? Number(assignedAgentId) : undefined,
      });

      if (!isMountedRef.current || requestId !== requestSeqRef.current) {
        return;
      }
      setTicketData(data);
    } catch (err: unknown) {
      if (!isMountedRef.current || requestId !== requestSeqRef.current) {
        return;
      }
      const apiErr = err as { message?: string };
      setError(apiErr.message || 'Failed to fetch tickets from server.');
    } finally {
      if (isMountedRef.current && requestId === requestSeqRef.current) {
        setIsLoading(false);
      }
    }
  }, [
    page,
    size,
    sortBy,
    direction,
    debouncedSearch,
    selectedStatus,
    selectedPriority,
    selectedCategory,
    assignedAgentId,
    user?.role,
  ]);

  useEffect(() => {
    fetchTickets();
  }, [fetchTickets]);

  // Handle sort header click
  const handleSort = (field: SortField) => {
    if (sortBy === field) {
      setDirection((prev) => (prev === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortBy(field);
      setDirection('desc');
    }
    setPage(0);
  };

  const getAriaSort = (field: SortField): 'ascending' | 'descending' | 'none' => {
    if (sortBy !== field) return 'none';
    return direction === 'asc' ? 'ascending' : 'descending';
  };

  const renderSortIcon = (field: SortField) => {
    if (sortBy !== field) {
      return (
        <ArrowUpDown
          className="w-3 h-3 text-slate-400 dark:text-slate-500"
          aria-hidden="true"
        />
      );
    }
    return direction === 'asc' ? (
      <ArrowUp
        className="w-3 h-3 text-indigo-600 dark:text-indigo-400"
        aria-hidden="true"
      />
    ) : (
      <ArrowDown
        className="w-3 h-3 text-indigo-600 dark:text-indigo-400"
        aria-hidden="true"
      />
    );
  };

  // Reset all filters
  const resetFilters = () => {
    setSearchInput('');
    setDebouncedSearch('');
    setSelectedStatus('');
    setSelectedPriority('');
    setSelectedCategory('');
    setAssignedAgentId('');
    setPage(0);
  };

  const hasActiveFilters = useMemo(() => {
    return !!(
      debouncedSearch ||
      selectedStatus ||
      selectedPriority ||
      selectedCategory ||
      assignedAgentId
    );
  }, [debouncedSearch, selectedStatus, selectedPriority, selectedCategory, assignedAgentId]);

  const isCustomer = user?.role === 'CUSTOMER';
  const isAdmin = user?.role === 'ADMIN';
  const hasTickets = !!(ticketData && ticketData.content.length > 0);

  return (
    <div className="flex-1 max-w-7xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight flex items-center gap-2">
            <TicketIcon
              className="w-6 h-6 text-indigo-600 dark:text-indigo-400"
              aria-hidden="true"
            />
            <span>
              {isCustomer
                ? 'My Support Tickets'
                : user?.role === 'AGENT'
                ? 'My Assigned Tickets'
                : 'All Support Tickets'}
            </span>
          </h1>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            {isCustomer
              ? 'View and monitor tickets submitted by your account'
              : user?.role === 'AGENT'
              ? 'Manage work queue and tickets assigned to you'
              : 'Global ticket management and operational monitoring'}
          </p>
        </div>

        {isCustomer && (
          <Link
            to="/tickets/new"
            className="inline-flex items-center justify-center rounded-lg text-sm font-medium transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-950 select-none active:scale-[0.98] bg-indigo-600 dark:bg-indigo-500 text-white hover:bg-indigo-700 dark:hover:bg-indigo-600 shadow-sm h-10 px-4 py-2"
          >
            <PlusCircle className="w-4 h-4 mr-1.5" aria-hidden="true" />
            <span>Submit Ticket</span>
          </Link>
        )}
      </div>

      {/* Filter & Search Bar */}
      <div className="bg-white dark:bg-slate-900 p-4 rounded-xl border border-slate-200/80 dark:border-slate-800 shadow-xs transition-colors space-y-3">
        <div
          className={`grid grid-cols-1 sm:grid-cols-2 ${
            isAdmin ? 'md:grid-cols-3 lg:grid-cols-6' : 'md:grid-cols-3 lg:grid-cols-5'
          } gap-3`}
        >
          {/* Search input (debounced 300ms) */}
          <div className="sm:col-span-2 lg:col-span-2 relative">
            <label htmlFor="ticket-search" className="sr-only">
              Search tickets
            </label>
            <Search
              className="w-4 h-4 text-slate-400 dark:text-slate-500 absolute left-3 top-1/2 -translate-y-1/2 pointer-events-none"
              aria-hidden="true"
            />
            <input
              id="ticket-search"
              type="text"
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              placeholder="Search by ID, title, or description..."
              aria-label="Search tickets"
              className="w-full pl-9 pr-8 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950/60 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 focus:border-indigo-500 dark:focus:border-indigo-400 transition-colors"
            />
            {searchInput && (
              <button
                type="button"
                onClick={() => {
                  setSearchInput('');
                  setDebouncedSearch('');
                  setPage(0);
                }}
                aria-label="Clear search"
                className="absolute right-2.5 top-1/2 -translate-y-1/2 p-0.5 rounded text-slate-400 hover:text-slate-600 dark:text-slate-500 dark:hover:text-slate-300 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
              >
                <X className="w-3.5 h-3.5" aria-hidden="true" />
              </button>
            )}
          </div>

          {/* Status Filter */}
          <div>
            <label htmlFor="status-filter" className="sr-only">
              Filter by status
            </label>
            <select
              id="status-filter"
              aria-label="Filter by status"
              value={selectedStatus}
              onChange={(e) => {
                setSelectedStatus(e.target.value);
                setPage(0);
              }}
              className="w-full px-2.5 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950/60 text-slate-700 dark:text-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 focus:border-indigo-500 dark:focus:border-indigo-400 transition-colors"
            >
              <option value="">Status: All</option>
              <option value="OPEN">Open</option>
              <option value="IN_PROGRESS">In Progress</option>
              <option value="RESOLVED">Resolved</option>
              <option value="CLOSED">Closed</option>
            </select>
          </div>

          {/* Priority Filter */}
          <div>
            <label htmlFor="priority-filter" className="sr-only">
              Filter by priority
            </label>
            <select
              id="priority-filter"
              aria-label="Filter by priority"
              value={selectedPriority}
              onChange={(e) => {
                setSelectedPriority(e.target.value);
                setPage(0);
              }}
              className="w-full px-2.5 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950/60 text-slate-700 dark:text-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 focus:border-indigo-500 dark:focus:border-indigo-400 transition-colors"
            >
              <option value="">Priority: All</option>
              <option value="LOW">Low</option>
              <option value="MEDIUM">Medium</option>
              <option value="HIGH">High</option>
              <option value="URGENT">Urgent</option>
            </select>
          </div>

          {/* Category Filter */}
          <div>
            <label htmlFor="category-filter" className="sr-only">
              Filter by category
            </label>
            <select
              id="category-filter"
              aria-label="Filter by category"
              value={selectedCategory}
              onChange={(e) => {
                setSelectedCategory(e.target.value);
                setPage(0);
              }}
              className="w-full px-2.5 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950/60 text-slate-700 dark:text-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 focus:border-indigo-500 dark:focus:border-indigo-400 transition-colors"
            >
              <option value="">Category: All</option>
              <option value="ACCOUNT_ACCESS">Account Access</option>
              <option value="PAYMENT">Payment</option>
              <option value="TECHNICAL_ISSUE">Technical Issue</option>
              <option value="BUG_REPORT">Bug Report</option>
              <option value="FEATURE_REQUEST">Feature Request</option>
              <option value="GENERAL_QUERY">General Query</option>
            </select>
          </div>

          {/* ADMIN Only: Agent ID filter */}
          {isAdmin && (
            <div>
              <label htmlFor="agent-id-filter" className="sr-only">
                Filter by assigned agent ID
              </label>
              <input
                id="agent-id-filter"
                type="number"
                aria-label="Filter by assigned agent ID"
                value={assignedAgentId}
                onChange={(e) => {
                  setAssignedAgentId(e.target.value);
                  setPage(0);
                }}
                placeholder="Agent ID..."
                className="w-full px-2.5 py-2 text-xs rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-950/60 text-slate-700 dark:text-slate-200 placeholder:text-slate-400 dark:placeholder:text-slate-500 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 focus:border-indigo-500 dark:focus:border-indigo-400 transition-colors"
              />
            </div>
          )}
        </div>

        {/* Active filter counter and Reset button */}
        {hasActiveFilters && (
          <div className="flex items-center justify-between pt-2 border-t border-slate-100 dark:border-slate-800 text-xs text-slate-500 dark:text-slate-400">
            <span className="flex items-center gap-1.5 text-indigo-600 dark:text-indigo-400 font-medium">
              <Filter className="w-3.5 h-3.5" aria-hidden="true" />
              Active filters applied
            </span>
            <button
              type="button"
              onClick={resetFilters}
              className="text-xs text-rose-600 dark:text-rose-400 hover:text-rose-700 dark:hover:text-rose-300 font-medium hover:underline focus:outline-none focus-visible:ring-2 focus-visible:ring-rose-500 rounded-sm cursor-pointer"
            >
              Clear all filters
            </button>
          </div>
        )}
      </div>

      {/* Error Banner */}
      {error && (
        <div
          role="alert"
          className="p-4 rounded-xl bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 text-rose-700 dark:text-rose-300 flex items-center justify-between gap-3 text-xs transition-colors"
        >
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{error}</span>
          </div>
          <Button variant="outline" size="sm" onClick={fetchTickets}>
            <RefreshCw className="w-3.5 h-3.5 mr-1" aria-hidden="true" /> Retry
          </Button>
        </div>
      )}

      {/* Ticket Data Container */}
      <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 shadow-card overflow-hidden transition-colors">
        {isLoading || (hasTickets && ticketData) ? (
          <>
            {/* Desktop / Tablet Data Table (>= 768px) — persistent header preserves keyboard focus during sort/filter */}
            <div className="hidden md:block overflow-x-auto">
              <table
                aria-label="Support tickets"
                className="w-full text-left border-collapse text-xs"
              >
                <caption className="sr-only">Support tickets list</caption>
                <thead>
                  <tr className="bg-slate-50/80 dark:bg-slate-800/60 border-b border-slate-200 dark:border-slate-800 text-slate-600 dark:text-slate-300 font-semibold uppercase tracking-wider text-[11px]">
                    <th scope="col" className="py-3 px-4 w-16">
                      ID
                    </th>
                    <th scope="col" className="py-3 px-4">
                      Title
                    </th>
                    <th
                      scope="col"
                      aria-sort={getAriaSort('status')}
                      className="py-3 px-4"
                    >
                      <button
                        type="button"
                        onClick={() => handleSort('status')}
                        className="inline-flex items-center gap-1 uppercase tracking-wider font-semibold hover:text-slate-900 dark:hover:text-slate-100 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm cursor-pointer select-none"
                      >
                        <span>Status</span>
                        {renderSortIcon('status')}
                      </button>
                    </th>
                    <th
                      scope="col"
                      aria-sort={getAriaSort('priority')}
                      className="py-3 px-4"
                    >
                      <button
                        type="button"
                        onClick={() => handleSort('priority')}
                        className="inline-flex items-center gap-1 uppercase tracking-wider font-semibold hover:text-slate-900 dark:hover:text-slate-100 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm cursor-pointer select-none"
                      >
                        <span>Priority</span>
                        {renderSortIcon('priority')}
                      </button>
                    </th>
                    <th scope="col" className="py-3 px-4">
                      Category
                    </th>
                    <th scope="col" className="py-3 px-4">
                      Assigned Agent
                    </th>
                    <th
                      scope="col"
                      aria-sort={getAriaSort('createdAt')}
                      className="py-3 px-4"
                    >
                      <button
                        type="button"
                        onClick={() => handleSort('createdAt')}
                        className="inline-flex items-center gap-1 uppercase tracking-wider font-semibold hover:text-slate-900 dark:hover:text-slate-100 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm cursor-pointer select-none"
                      >
                        <span>Created</span>
                        {renderSortIcon('createdAt')}
                      </button>
                    </th>
                  </tr>
                </thead>

                <tbody className="divide-y divide-slate-100 dark:divide-slate-800 text-slate-700 dark:text-slate-300">
                  {isLoading ? (
                    Array.from({ length: 5 }).map((_, idx) => (
                      <tr key={idx} className="animate-pulse">
                        <td className="py-4 px-4"><div className="h-4 w-8 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-48 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-20 bg-slate-200 dark:bg-slate-800 rounded-full" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-14 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-24 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-20 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                        <td className="py-4 px-4"><div className="h-4 w-20 bg-slate-200 dark:bg-slate-800 rounded" /></td>
                      </tr>
                    ))
                  ) : (
                    ticketData!.content.map((ticket) => (
                      <tr
                        key={ticket.id}
                        className="hover:bg-indigo-50/30 dark:hover:bg-slate-800/40 transition-colors group"
                      >
                        <td className="py-3.5 px-4 font-mono font-medium text-slate-500 dark:text-slate-400">
                          #{ticket.id}
                        </td>
                        <td className="py-3.5 px-4 font-medium">
                          <Link
                            to={`/tickets/${ticket.id}`}
                            className="text-slate-900 dark:text-slate-100 group-hover:text-indigo-600 dark:group-hover:text-indigo-400 hover:underline focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
                          >
                            {ticket.title}
                          </Link>
                        </td>
                        <td className="py-3.5 px-4">
                          <StatusBadge status={ticket.status} />
                        </td>
                        <td className="py-3.5 px-4">
                          <PriorityBadge priority={ticket.priority} />
                        </td>
                        <td className="py-3.5 px-4">
                          <CategoryBadge category={ticket.category} />
                        </td>
                        <td className="py-3.5 px-4">
                          {ticket.assignedTo !== null ? (
                            <span className="inline-flex items-center gap-1 font-mono text-slate-700 dark:text-slate-300 bg-slate-100 dark:bg-slate-800 border border-slate-200/70 dark:border-slate-700 px-2 py-0.5 rounded text-[11px]">
                              <UserCheck
                                className="w-3 h-3 text-slate-500 dark:text-slate-400"
                                aria-hidden="true"
                              />
                              Agent #{ticket.assignedTo}
                            </span>
                          ) : (
                            <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium bg-amber-50 dark:bg-amber-950/50 text-amber-700 dark:text-amber-300 border border-amber-200/60 dark:border-amber-800/60">
                              Unassigned
                            </span>
                          )}
                        </td>
                        <td className="py-3.5 px-4 text-slate-500 dark:text-slate-400 whitespace-nowrap">
                          {formatTicketTime(ticket.createdAt)}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            {/* Mobile Stacked Ticket Cards (< 768px) */}
            {isLoading ? (
              <div className="md:hidden divide-y divide-slate-100 dark:divide-slate-800" aria-label="Loading tickets">
                {Array.from({ length: 3 }).map((_, idx) => (
                  <div key={idx} className="p-4 space-y-3 animate-pulse">
                    <div className="flex items-center justify-between">
                      <div className="h-4 w-12 bg-slate-200 dark:bg-slate-800 rounded" />
                      <div className="h-5 w-20 bg-slate-200 dark:bg-slate-800 rounded-full" />
                    </div>
                    <div className="h-4 w-3/4 bg-slate-200 dark:bg-slate-800 rounded" />
                    <div className="flex gap-2">
                      <div className="h-5 w-20 bg-slate-200 dark:bg-slate-800 rounded" />
                      <div className="h-5 w-16 bg-slate-200 dark:bg-slate-800 rounded" />
                    </div>
                  </div>
                ))}
              </div>
            ) : (
              <div
                data-testid="mobile-ticket-list"
                className="md:hidden divide-y divide-slate-100 dark:divide-slate-800"
              >
                {ticketData!.content.map((ticket) => (
                  <article
                    key={ticket.id}
                    className="p-4 space-y-2.5 hover:bg-slate-50/70 dark:hover:bg-slate-800/40 transition-colors"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono text-xs font-bold text-slate-500 dark:text-slate-400">
                        #{ticket.id}
                      </span>
                      <StatusBadge status={ticket.status} />
                    </div>

                    <Link
                      to={`/tickets/${ticket.id}`}
                      className="block font-semibold text-sm text-slate-900 dark:text-slate-100 hover:text-indigo-600 dark:hover:text-indigo-400 transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                    >
                      {ticket.title}
                    </Link>

                    <div className="flex flex-wrap items-center gap-2 pt-0.5">
                      <PriorityBadge priority={ticket.priority} />
                      <CategoryBadge category={ticket.category} />
                      {ticket.assignedTo !== null ? (
                        <span className="inline-flex items-center gap-1 font-mono text-slate-700 dark:text-slate-300 bg-slate-100 dark:bg-slate-800 border border-slate-200/70 dark:border-slate-700 px-2 py-0.5 rounded text-[11px]">
                          <UserCheck
                            className="w-3 h-3 text-slate-500 dark:text-slate-400"
                            aria-hidden="true"
                          />
                          Agent #{ticket.assignedTo}
                        </span>
                      ) : (
                        <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium bg-amber-50 dark:bg-amber-950/50 text-amber-700 dark:text-amber-300 border border-amber-200/60 dark:border-amber-800/60">
                          Unassigned
                        </span>
                      )}
                    </div>

                    <div className="flex items-center justify-between text-xs text-slate-500 dark:text-slate-400 pt-2 border-t border-slate-100 dark:border-slate-800">
                      <span>{formatTicketTime(ticket.createdAt)}</span>
                      <Link
                        to={`/tickets/${ticket.id}`}
                        aria-label={`View details for ticket #${ticket.id}`}
                        className="inline-flex items-center gap-1 font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                      >
                        <span>View details</span>
                        <ArrowRight className="w-3 h-3" aria-hidden="true" />
                      </Link>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </>
        ) : (
          /* Shared Empty State */
          <div className="py-12 px-4 text-center">
            <div className="max-w-sm mx-auto flex flex-col items-center justify-center space-y-3">
              <div className="p-3 rounded-full bg-slate-100 dark:bg-slate-800 text-slate-500 dark:text-slate-400">
                <TicketIcon className="w-8 h-8" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-semibold text-slate-900 dark:text-slate-100">
                {hasActiveFilters ? 'No matching tickets' : 'No tickets found'}
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400">
                {hasActiveFilters
                  ? 'Try adjusting your search criteria or reset your filters.'
                  : isCustomer
                  ? 'You have not submitted any support tickets yet.'
                  : 'There are currently no tickets in this queue.'}
              </p>
              {hasActiveFilters ? (
                <Button variant="outline" size="sm" onClick={resetFilters}>
                  Clear filters
                </Button>
              ) : (
                isCustomer && (
                  <Link
                    to="/tickets/new"
                    className="inline-flex items-center justify-center rounded-lg text-xs font-medium transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 select-none active:scale-[0.98] bg-indigo-600 dark:bg-indigo-500 text-white hover:bg-indigo-700 dark:hover:bg-indigo-600 shadow-sm h-8 px-3"
                  >
                    Submit your first ticket
                  </Link>
                )
              )}
            </div>
          </div>
        )}

        {/* Pagination Footer */}
        {ticketData && ticketData.totalPages > 0 && (
          <div className="p-4 bg-slate-50/60 dark:bg-slate-800/40 border-t border-slate-200 dark:border-slate-800 flex flex-col sm:flex-row items-center justify-between gap-3 text-xs text-slate-500 dark:text-slate-400 transition-colors">
            {/* Accurate count sourced strictly from totalElements */}
            <div>
              Showing{' '}
              <span className="font-semibold text-slate-700 dark:text-slate-200">
                {ticketData.totalElements === 0 ? 0 : ticketData.page * ticketData.size + 1}
              </span>{' '}
              to{' '}
              <span className="font-semibold text-slate-700 dark:text-slate-200">
                {Math.min((ticketData.page + 1) * ticketData.size, ticketData.totalElements)}
              </span>{' '}
              of{' '}
              <span className="font-semibold text-slate-700 dark:text-slate-200">
                {ticketData.totalElements}
              </span>{' '}
              tickets
            </div>

            <div className="flex items-center gap-3">
              {/* Page Size Selector */}
              <div className="flex items-center gap-1.5">
                <label htmlFor="ticket-page-size">Rows:</label>
                <select
                  id="ticket-page-size"
                  aria-label="Rows per page"
                  value={size}
                  onChange={(e) => {
                    setSize(Number(e.target.value));
                    setPage(0);
                  }}
                  className="px-2 py-1 rounded border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 text-slate-700 dark:text-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                >
                  <option value={10}>10</option>
                  <option value={20}>20</option>
                  <option value={50}>50</option>
                </select>
              </div>

              {/* Page Navigation Controls */}
              <div className="flex items-center gap-1">
                <Button
                  variant="outline"
                  size="sm"
                  disabled={ticketData.first || isLoading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                  title="Previous page"
                  aria-label="Previous page"
                >
                  <ChevronLeft className="w-4 h-4" aria-hidden="true" />
                </Button>
                <span className="px-2 font-medium text-slate-700 dark:text-slate-200">
                  Page {ticketData.page + 1} of {ticketData.totalPages}
                </span>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={ticketData.last || isLoading}
                  onClick={() => setPage((p) => Math.min(ticketData.totalPages - 1, p + 1))}
                  title="Next page"
                  aria-label="Next page"
                >
                  <ChevronRight className="w-4 h-4" aria-hidden="true" />
                </Button>
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
