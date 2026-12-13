import { describe, expect, it, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, cleanup, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { NotificationBell } from '@/components/notifications/NotificationBell';
import * as notificationsApi from '@/lib/api/notifications';

const mockNavigate = vi.fn();

vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom');
  return {
    ...actual,
    useNavigate: () => mockNavigate,
  };
});

vi.mock('@/lib/api/notifications');

describe('NotificationBell Accessibility & Interactions', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(notificationsApi.getUnreadCountApi).mockResolvedValue({ unreadCount: 1 });
    vi.mocked(notificationsApi.markNotificationAsReadApi).mockResolvedValue(undefined);
  });

  afterEach(() => {
    cleanup();
  });

  it('renders semantic button elements for notification items and mark-as-read action', async () => {
    const user = userEvent.setup();
    vi.mocked(notificationsApi.getMyNotificationsApi).mockResolvedValue({
      content: [
        {
          id: 42,
          ticketId: 105,
          type: 'TICKET_UPDATED',
          message: 'Your ticket #105 status changed to IN_PROGRESS.',
          read: false,
          createdAt: '2026-12-01T00:00:00Z',
        },
      ],
      page: 0,
      size: 5,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });

    render(
      <MemoryRouter>
        <NotificationBell />
      </MemoryRouter>
    );

    const trigger = await screen.findByRole('button', { name: 'View notifications' });
    await user.click(trigger);

    const notificationBtn = await screen.findByRole('button', {
      name: /Unread notification: Your ticket #105 status changed to IN_PROGRESS\./i,
    });
    expect(notificationBtn.tagName).toBe('BUTTON');

    const markReadBtn = screen.getByRole('button', { name: 'Mark notification as read' });
    expect(markReadBtn.tagName).toBe('BUTTON');

    // Mark as read via keyboard/click without navigating away
    await user.click(markReadBtn);
    await waitFor(() => {
      expect(notificationsApi.markNotificationAsReadApi).toHaveBeenCalledWith(42);
    });
    expect(mockNavigate).not.toHaveBeenCalled();

    // Activate notification item via keyboard Enter / click
    notificationBtn.focus();
    await user.keyboard('{Enter}');
    expect(mockNavigate).toHaveBeenCalledWith('/tickets/105');
  });

  it('supports keyboard activation on trigger and renders empty state with dark-mode contrast classes', async () => {
    const user = userEvent.setup();
    vi.mocked(notificationsApi.getUnreadCountApi).mockResolvedValue({ unreadCount: 0 });
    vi.mocked(notificationsApi.getMyNotificationsApi).mockResolvedValue({
      content: [],
      page: 0,
      size: 5,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });

    render(
      <MemoryRouter>
        <NotificationBell />
      </MemoryRouter>
    );

    const trigger = await screen.findByRole('button', { name: 'View notifications' });
    trigger.focus();
    await user.keyboard('{Enter}');

    const emptyHeading = await screen.findByText('No notifications');
    expect(emptyHeading.className).toContain('dark:text-slate-200');
  });
});
