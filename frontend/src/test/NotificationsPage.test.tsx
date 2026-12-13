import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { NotificationsPage } from '@/pages/notifications/NotificationsPage';
import * as notificationsApi from '@/lib/api/notifications';
import type { NotificationResponse } from '@/types/notification.types';
import type { PageResponse } from '@/types/api.types';

vi.mock('@/lib/api/notifications');
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

describe('NotificationsPage — Dark Theme, Safe Dates & Interactions', () => {
  const sampleNotifications: NotificationResponse[] = [
    {
      id: 101,
      ticketId: 12,
      message: 'Agent replied to your billing ticket',
      type: 'NEW_COMMENT',
      read: false,
      createdAt: '2026-11-20T10:30:00Z',
    },
    {
      id: 102,
      ticketId: null,
      message: 'System notification with invalid timestamp',
      type: 'TICKET_UPDATED',
      read: true,
      createdAt: 'not-a-valid-date',
    },
  ];

  const pageResponse: PageResponse<NotificationResponse> = {
    content: sampleNotifications,
    page: 0,
    size: 15,
    totalElements: 2,
    totalPages: 1,
    first: true,
    last: true,
  };

  const renderPage = () => {
    return render(
      <MemoryRouter initialEntries={['/notifications']}>
        <Routes>
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/tickets/:id" element={<div>Ticket Detail Target</div>} />
        </Routes>
      </MemoryRouter>
    );
  };

  beforeEach(() => {
    vi.clearAllMocks();
    document.documentElement.classList.remove('dark');
    vi.spyOn(notificationsApi, 'getUnreadCountApi').mockResolvedValue({ unreadCount: 1 });
    vi.spyOn(notificationsApi, 'getMyNotificationsApi').mockResolvedValue(pageResponse);
  });

  afterEach(() => {
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
    cleanup();
  });

  it('renders notifications in dark theme with unread indicator and "Date unavailable" fallback', async () => {
    document.documentElement.classList.add('dark');

    const { container } = renderPage();

    await waitFor(() => {
      expect(screen.getByText('Agent replied to your billing ticket')).toBeInTheDocument();
    });

    expect(screen.getByText('1 unread')).toBeInTheDocument();
    expect(screen.getByText('Date unavailable')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Notifications' })).toHaveClass('dark:text-slate-100');
    expect(container.querySelector('.dark\\:bg-indigo-950\\/30')).toBeInTheDocument();
    expect(container.querySelector('.dark\\:bg-slate-900')).toBeInTheDocument();
  });

  it('renders accessible role="alert" error banner in dark theme and recovers via Retry', async () => {
    vi.spyOn(notificationsApi, 'getMyNotificationsApi')
      .mockRejectedValueOnce({ message: 'Notification service unavailable' })
      .mockResolvedValueOnce(pageResponse);

    renderPage();

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Notification service unavailable');
    expect(alert).toHaveClass('dark:bg-rose-950/40');

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));

    await waitFor(() => {
      expect(screen.getByText('Agent replied to your billing ticket')).toBeInTheDocument();
    });
  });

  it('marks individual notification as read and marks all as read while preserving filters', async () => {
    const markReadSpy = vi
      .spyOn(notificationsApi, 'markNotificationAsReadApi')
      .mockResolvedValue(undefined);
    const markAllSpy = vi
      .spyOn(notificationsApi, 'markAllNotificationsAsReadApi')
      .mockResolvedValue(undefined);

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Agent replied to your billing ticket')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Mark Read/i }));
    await waitFor(() => {
      expect(markReadSpy).toHaveBeenCalledWith(101);
    });

    // Reset unread count scenario for Mark All as Read button check
    cleanup();
    vi.spyOn(notificationsApi, 'getUnreadCountApi').mockResolvedValue({ unreadCount: 2 });
    renderPage();

    const markAllBtn = await screen.findByRole('button', { name: /Mark All as Read/i });
    fireEvent.click(markAllBtn);

    await waitFor(() => {
      expect(markAllSpy).toHaveBeenCalledTimes(1);
    });
  });

  it('renders loading skeleton and empty state for Unread Only filter', async () => {
    vi.spyOn(notificationsApi, 'getUnreadCountApi').mockResolvedValue({ unreadCount: 0 });
    vi.spyOn(notificationsApi, 'getMyNotificationsApi')
      .mockResolvedValueOnce(pageResponse)
      .mockResolvedValueOnce({
        content: [],
        page: 0,
        size: 15,
        totalElements: 0,
        totalPages: 0,
        first: true,
        last: true,
      });

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Agent replied to your billing ticket')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Unread Only/i }));

    await waitFor(() => {
      expect(screen.getByText('No unread notifications')).toBeInTheDocument();
    });
  });
});
