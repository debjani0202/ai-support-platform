import { useState, useEffect, useCallback } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  getMyNotificationsApi,
  getUnreadCountApi,
  markNotificationAsReadApi,
  markAllNotificationsAsReadApi,
} from '@/lib/api/notifications';
import type { NotificationResponse } from '@/types/notification.types';
import type { PageResponse } from '@/types/api.types';
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/Card';
import { Button } from '@/components/ui/Button';
import {
  Bell,
  Check,
  CheckCheck,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
  Inbox,
  AlertCircle,
  Filter,
  Loader2,
} from 'lucide-react';
import { formatSafeDate } from '@/lib/utils/date';
import { toast } from 'sonner';

export function NotificationsPage() {
  const navigate = useNavigate();
  const [pageData, setPageData] = useState<PageResponse<NotificationResponse> | null>(null);
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [page, setPage] = useState<number>(0);
  const [unreadOnly, setUnreadOnly] = useState<boolean>(false);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [isMarkingAllAsRead, setIsMarkingAllAsRead] = useState<boolean>(false);

  const fetchUnreadCount = useCallback(async () => {
    try {
      const data = await getUnreadCountApi();
      setUnreadCount(data.unreadCount);
    } catch {
      // Ignored
    }
  }, []);

  const fetchNotifications = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await getMyNotificationsApi({
        page,
        size: 15,
        unreadOnly,
      });
      setPageData(data);
    } catch (err: unknown) {
      const apiErr = err as { message?: string };
      setError(apiErr.message || 'Failed to load notifications.');
    } finally {
      setIsLoading(false);
    }
  }, [page, unreadOnly]);

  useEffect(() => {
    fetchNotifications();
    fetchUnreadCount();
  }, [fetchNotifications, fetchUnreadCount]);

  const handleMarkAsRead = async (id: number, e: React.MouseEvent) => {
    e.stopPropagation();
    try {
      await markNotificationAsReadApi(id);
      toast.success('Notification marked as read.');
      setPageData((prev) => {
        if (!prev) return null;
        return {
          ...prev,
          content: prev.content.map((n) =>
            n.id === id ? { ...n, read: true } : n
          ),
        };
      });
      setUnreadCount((prev) => Math.max(0, prev - 1));
    } catch (err: unknown) {
      const apiErr = err as { message?: string };
      toast.error(apiErr.message || 'Failed to mark notification as read.');
    }
  };

  const handleMarkAllAsRead = async () => {
    if (isMarkingAllAsRead || unreadCount === 0) return;
    setIsMarkingAllAsRead(true);
    try {
      await markAllNotificationsAsReadApi();
      toast.success('All notifications marked as read.');
      setUnreadCount(0);
      if (unreadOnly) {
        setPage(0);
        try {
          const data = await getMyNotificationsApi({
            page: 0,
            size: 15,
            unreadOnly: true,
          });
          setPageData(data);
        } catch {
          setPageData((prev) =>
            prev
              ? {
                  ...prev,
                  content: [],
                  totalElements: 0,
                  totalPages: 0,
                }
              : null
          );
        }
      } else {
        setPageData((prev) => {
          if (!prev) return null;
          return {
            ...prev,
            content: prev.content.map((n) => ({ ...n, read: true })),
          };
        });
      }
    } catch (err: unknown) {
      const apiErr = err as { message?: string };
      toast.error(apiErr.message || 'Failed to mark all notifications as read.');
    } finally {
      setIsMarkingAllAsRead(false);
    }
  };

  const handleNotificationClick = (notification: NotificationResponse) => {
    if (!notification.read) {
      markNotificationAsReadApi(notification.id)
        .then(() => {
          setUnreadCount((prev) => Math.max(0, prev - 1));
        })
        .catch(() => {});
    }
    if (notification.ticketId) {
      navigate(`/tickets/${notification.ticketId}`);
    }
  };

  return (
    <div className="flex-1 max-w-5xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      {/* Page Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2.5">
            <h1 className="text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
              Notifications
            </h1>
            {unreadCount > 0 && (
              <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400 border border-rose-200/80 dark:border-rose-800/60">
                {unreadCount} unread
              </span>
            )}
          </div>
          <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
            Real-time system updates on ticket assignments, status changes, and replies.
          </p>
        </div>

        {/* Header Actions */}
        <div className="flex flex-wrap items-center gap-2.5 self-start sm:self-auto">
          {unreadCount > 0 && (
            <Button
              variant="outline"
              size="sm"
              onClick={handleMarkAllAsRead}
              disabled={isMarkingAllAsRead}
              className="text-xs font-medium text-slate-700 dark:text-slate-200 hover:text-indigo-600 dark:hover:text-indigo-400 border-slate-200/80 dark:border-slate-700 shadow-xs"
            >
              {isMarkingAllAsRead ? (
                <Loader2 className="w-3.5 h-3.5 mr-1.5 animate-spin" aria-hidden="true" />
              ) : (
                <CheckCheck className="w-3.5 h-3.5 mr-1.5 text-indigo-600 dark:text-indigo-400" aria-hidden="true" />
              )}
              <span>{isMarkingAllAsRead ? 'Marking all read...' : 'Mark All as Read'}</span>
            </Button>
          )}

          {/* Filter Pills */}
          <div className="flex items-center gap-1.5 p-1 bg-white dark:bg-slate-900 border border-slate-200/80 dark:border-slate-800 rounded-lg shadow-xs transition-colors">
            <button
              type="button"
              onClick={() => {
                setUnreadOnly(false);
                setPage(0);
              }}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer ${
                !unreadOnly
                  ? 'bg-indigo-600 dark:bg-indigo-500 text-white shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-50 dark:hover:bg-slate-800/60'
              }`}
            >
              All Notifications
            </button>
            <button
              type="button"
              onClick={() => {
                setUnreadOnly(true);
                setPage(0);
              }}
              className={`px-3 py-1.5 text-xs font-semibold rounded-md transition-colors flex items-center gap-1 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer ${
                unreadOnly
                  ? 'bg-indigo-600 dark:bg-indigo-500 text-white shadow-xs'
                  : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-50 dark:hover:bg-slate-800/60'
              }`}
            >
              <Filter className="w-3 h-3" aria-hidden="true" />
              <span>Unread Only</span>
            </button>
          </div>
        </div>
      </div>

      {/* Error Alert */}
      {error && (
        <div
          role="alert"
          className="p-4 bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 rounded-xl text-rose-700 dark:text-rose-300 flex items-center justify-between gap-3 text-xs transition-colors"
        >
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{error}</span>
          </div>
          <Button variant="outline" size="sm" onClick={fetchNotifications}>
            Retry
          </Button>
        </div>
      )}

      {/* Notifications List Card */}
      <Card>
        <CardHeader className="pb-3 border-b border-slate-100 dark:border-slate-800">
          <div className="flex items-center justify-between">
            <CardTitle className="text-base flex items-center gap-2">
              <Bell className="w-4 h-4 text-indigo-600 dark:text-indigo-400" aria-hidden="true" />
              <span>Inbox Activity</span>
            </CardTitle>
            {pageData && (
              <span className="text-xs text-slate-500 dark:text-slate-400 font-mono">
                {pageData.totalElements} total
              </span>
            )}
          </div>
        </CardHeader>

        <CardContent className="p-0">
          {/* Loading Skeletons */}
          {isLoading && (
            <div
              aria-label="Loading notifications"
              className="divide-y divide-slate-100 dark:divide-slate-800 p-4 space-y-4 animate-pulse"
            >
              {Array.from({ length: 4 }).map((_, i) => (
                <div key={i} className="pt-3 first:pt-0 space-y-2">
                  <div className="h-4 w-1/3 bg-slate-200 dark:bg-slate-800 rounded" />
                  <div className="h-3 w-3/4 bg-slate-200 dark:bg-slate-800 rounded" />
                </div>
              ))}
            </div>
          )}

          {/* Empty State */}
          {!isLoading && (!pageData || pageData.content.length === 0) && (
            <div className="p-12 text-center text-slate-500 dark:text-slate-400 space-y-3">
              <Inbox className="w-10 h-10 mx-auto text-slate-300 dark:text-slate-600 stroke-1" aria-hidden="true" />
              <div>
                <p className="text-sm font-semibold text-slate-800 dark:text-slate-100">
                  {unreadOnly ? 'No unread notifications' : 'No notifications found'}
                </p>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                  {unreadOnly
                    ? 'You have reviewed all your recent activity.'
                    : 'Activity updates for your tickets will appear here.'}
                </p>
              </div>
              {unreadOnly && (
                <Button
                  variant="outline"
                  size="sm"
                  onClick={() => {
                    setUnreadOnly(false);
                    setPage(0);
                  }}
                >
                  View All Notifications
                </Button>
              )}
            </div>
          )}

          {/* Notification Rows */}
          {!isLoading && pageData && pageData.content.length > 0 && (
            <div className="divide-y divide-slate-100 dark:divide-slate-800">
              {pageData.content.map((n) => (
                <div
                  key={n.id}
                  onClick={() => handleNotificationClick(n)}
                  className={`p-4 flex items-start gap-4 transition-colors cursor-pointer hover:bg-slate-50/80 dark:hover:bg-slate-800/50 ${
                    !n.read
                      ? 'bg-indigo-50/30 dark:bg-indigo-950/30'
                      : 'bg-white dark:bg-slate-900'
                  }`}
                >
                  {/* Read indicator dot */}
                  <div className="pt-1">
                    <span
                      aria-hidden="true"
                      className={`inline-block w-2.5 h-2.5 rounded-full ${
                        !n.read
                          ? 'bg-indigo-600 dark:bg-indigo-400 ring-4 ring-indigo-100 dark:ring-indigo-950/80'
                          : 'bg-slate-200 dark:bg-slate-700'
                      }`}
                    />
                  </div>

                  <div className="flex-1 min-w-0 space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 border border-slate-200/60 dark:border-slate-700 font-mono">
                        {n.type}
                      </span>

                      {n.ticketId && (
                        <Link
                          to={`/tickets/${n.ticketId}`}
                          onClick={(e) => e.stopPropagation()}
                          className="inline-flex items-center gap-1 text-[11px] font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
                        >
                          <span>Ticket #{n.ticketId}</span>
                          <ExternalLink className="w-3 h-3" aria-hidden="true" />
                        </Link>
                      )}

                      <span className="text-[11px] text-slate-500 dark:text-slate-400">
                        {formatSafeDate(n.createdAt, 'PPp')}
                      </span>
                    </div>

                    <p className="text-sm text-slate-900 dark:text-slate-100 leading-snug break-words">
                      {n.message}
                    </p>
                  </div>

                  {/* Mark as read button */}
                  {!n.read && (
                    <Button
                      variant="ghost"
                      size="sm"
                      onClick={(e) => handleMarkAsRead(n.id, e)}
                      className="text-xs text-slate-600 dark:text-slate-300 hover:text-indigo-600 dark:hover:text-indigo-400 hover:bg-indigo-50 dark:hover:bg-indigo-950/50 shrink-0"
                      title="Mark as read"
                    >
                      <Check className="w-3.5 h-3.5 mr-1" aria-hidden="true" />
                      <span>Mark Read</span>
                    </Button>
                  )}
                </div>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      {/* Pagination Bar */}
      {pageData && pageData.totalPages > 1 && (
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs text-slate-500 dark:text-slate-400 px-1">
          <span>
            Page {pageData.page + 1} of {pageData.totalPages} ({pageData.totalElements} total notifications)
          </span>

          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPage((prev) => Math.max(0, prev - 1))}
              disabled={pageData.first || isLoading}
            >
              <ChevronLeft className="w-3.5 h-3.5 mr-1" aria-hidden="true" />
              Previous
            </Button>
            <Button
              variant="outline"
              size="sm"
              onClick={() => setPage((prev) => prev + 1)}
              disabled={pageData.last || isLoading}
            >
              Next
              <ChevronRight className="w-3.5 h-3.5 ml-1" aria-hidden="true" />
            </Button>
          </div>
        </div>
      )}
      </div>
  );
}
