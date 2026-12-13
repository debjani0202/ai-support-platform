import { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import {
  getMyNotificationsApi,
  getUnreadCountApi,
  markNotificationAsReadApi,
} from '@/lib/api/notifications';
import type { NotificationResponse } from '@/types/notification.types';
import { Bell, Check, ExternalLink, Loader2, Inbox } from 'lucide-react';
import { formatDistanceToNow, parseISO } from 'date-fns';
import { toast } from 'sonner';

export function NotificationBell() {
  const navigate = useNavigate();
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [notifications, setNotifications] = useState<NotificationResponse[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [isOpen, setIsOpen] = useState<boolean>(false);

  // Fetch unread count
  const fetchUnreadCount = useCallback(async () => {
    try {
      const data = await getUnreadCountApi();
      setUnreadCount(data.unreadCount);
    } catch {
      // Silently ignore if unauthenticated or network failure
    }
  }, []);

  // Fetch recent notifications when dropdown opens
  const fetchRecent = useCallback(async () => {
    setIsLoading(true);
    try {
      const pageData = await getMyNotificationsApi({ page: 0, size: 5 });
      setNotifications(pageData.content);
    } catch {
      // Silently fail in dropdown preview
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchUnreadCount();
    // Poll unread count every 30 seconds
    const interval = setInterval(fetchUnreadCount, 30000);
    return () => clearInterval(interval);
  }, [fetchUnreadCount]);

  const handleOpenChange = (open: boolean) => {
    setIsOpen(open);
    if (open) {
      fetchRecent();
      fetchUnreadCount();
    }
  };

  const handleMarkAsRead = async (id: number, e?: React.MouseEvent) => {
    e?.stopPropagation();
    try {
      await markNotificationAsReadApi(id);
      setNotifications((prev) =>
        prev.map((n) => (n.id === id ? { ...n, read: true } : n))
      );
      setUnreadCount((prev) => Math.max(0, prev - 1));
      toast.success('Notification marked as read.');
    } catch (err: unknown) {
      const apiErr = err as { message?: string };
      toast.error(apiErr.message || 'Failed to mark notification as read.');
    }
  };

  const handleItemClick = (notification: NotificationResponse) => {
    if (!notification.read) {
      markNotificationAsReadApi(notification.id)
        .then(() => {
          setUnreadCount((prev) => Math.max(0, prev - 1));
        })
        .catch(() => {});
    }
    setIsOpen(false);
    if (notification.ticketId) {
      navigate(`/tickets/${notification.ticketId}`);
    } else {
      navigate('/notifications');
    }
  };

  return (
    <DropdownMenu.Root open={isOpen} onOpenChange={handleOpenChange}>
      <DropdownMenu.Trigger asChild>
        <button
          type="button"
          aria-label="View notifications"
          className="relative p-2 rounded-lg text-slate-500 dark:text-slate-400 hover:text-slate-800 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
        >
          <Bell className="w-4 h-4" aria-hidden="true" />
          {unreadCount > 0 && (
            <span className="absolute top-1 right-1 flex items-center justify-center min-w-4 h-4 px-1 rounded-full text-[10px] font-bold bg-rose-600 text-white shadow-xs animate-in zoom-in-75">
              {unreadCount > 99 ? '99+' : unreadCount}
            </span>
          )}
        </button>
      </DropdownMenu.Trigger>

      <DropdownMenu.Portal>
        <DropdownMenu.Content
          align="end"
          sideOffset={8}
          className="w-80 sm:w-96 rounded-xl bg-white dark:bg-slate-900 p-0 shadow-xl border border-slate-200 dark:border-slate-800 z-50 animate-in fade-in zoom-in-95 duration-150 focus:outline-none"
        >
          {/* Header */}
          <div className="flex items-center justify-between p-3.5 border-b border-slate-100 dark:border-slate-800">
            <div className="flex items-center gap-2">
              <span className="text-xs font-bold text-slate-900 dark:text-slate-100">Notifications</span>
              {unreadCount > 0 && (
                <span className="px-1.5 py-0.2 rounded-full text-[10px] font-semibold bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400 border border-rose-200/60 dark:border-rose-800/60">
                  {unreadCount} unread
                </span>
              )}
            </div>
            <button
              type="button"
              onClick={() => {
                setIsOpen(false);
                navigate('/notifications');
              }}
              className="text-[11px] font-medium text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 transition-colors flex items-center gap-1 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm cursor-pointer"
            >
              <span>View All</span>
              <ExternalLink className="w-3 h-3" aria-hidden="true" />
            </button>
          </div>

          {/* List Content */}
          <div className="max-h-80 overflow-y-auto divide-y divide-slate-100 dark:divide-slate-800">
            {isLoading ? (
              <div className="p-8 flex items-center justify-center text-slate-500 dark:text-slate-400 gap-2 text-xs">
                <Loader2 className="w-4 h-4 animate-spin" aria-hidden="true" />
                <span>Loading notifications...</span>
              </div>
            ) : notifications.length === 0 ? (
              <div className="p-8 text-center text-slate-500 dark:text-slate-400 space-y-1">
                <Inbox className="w-7 h-7 mx-auto text-slate-300 dark:text-slate-600 stroke-1" aria-hidden="true" />
                <p className="text-xs font-medium text-slate-700 dark:text-slate-200">No notifications</p>
                <p className="text-[11px] text-slate-500 dark:text-slate-400">You are all caught up!</p>
              </div>
            ) : (
              notifications.map((n) => (
                <div
                  key={n.id}
                  className={`flex items-start gap-1.5 transition-colors hover:bg-slate-50 dark:hover:bg-slate-800/60 ${
                    !n.read ? 'bg-indigo-50/30 dark:bg-indigo-950/30' : ''
                  }`}
                >
                  <button
                    type="button"
                    onClick={() => handleItemClick(n)}
                    aria-label={`${n.read ? 'Read' : 'Unread'} notification: ${n.message}`}
                    className="flex-1 min-w-0 p-3 text-left flex items-start gap-2.5 focus:outline-none focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-indigo-500 rounded-sm cursor-pointer"
                  >
                    <div className="pt-0.5 shrink-0">
                      <span
                        aria-hidden="true"
                        className={`inline-block w-2 h-2 rounded-full ${
                          !n.read ? 'bg-indigo-600 dark:bg-indigo-400' : 'bg-transparent'
                        }`}
                      />
                    </div>

                    <div className="flex-1 min-w-0 space-y-0.5">
                      <p className="text-xs text-slate-800 dark:text-slate-200 leading-snug break-words">
                        {n.message}
                      </p>
                      <div className="flex items-center gap-2 text-[10px] text-slate-500 dark:text-slate-400">
                        <span>{n.type}</span>
                        <span aria-hidden="true">•</span>
                        <span>
                          {formatDistanceToNow(parseISO(n.createdAt), { addSuffix: true })}
                        </span>
                      </div>
                    </div>
                  </button>

                  {!n.read && (
                    <button
                      type="button"
                      onClick={(e) => handleMarkAsRead(n.id, e)}
                      aria-label="Mark notification as read"
                      title="Mark as read"
                      className="m-2 p-1.5 rounded text-slate-500 dark:text-slate-400 hover:text-indigo-600 dark:hover:text-indigo-400 hover:bg-indigo-50 dark:hover:bg-indigo-950/50 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 transition-colors shrink-0 cursor-pointer"
                    >
                      <Check className="w-3.5 h-3.5" aria-hidden="true" />
                    </button>
                  )}
                </div>
              ))
            )}
          </div>

          {/* Footer */}
          <div className="p-2 border-t border-slate-100 dark:border-slate-800 bg-slate-50/60 dark:bg-slate-800/40 rounded-b-xl text-center">
            <button
              type="button"
              onClick={() => {
                setIsOpen(false);
                navigate('/notifications');
              }}
              className="text-xs font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 py-1 px-3 rounded transition-colors w-full focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
            >
              Go to Notifications Page →
            </button>
          </div>
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  );
}
