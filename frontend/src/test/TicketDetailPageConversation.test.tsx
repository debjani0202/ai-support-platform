import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route, useNavigate } from 'react-router-dom';
import { TicketDetailPage } from '@/pages/tickets/TicketDetailPage';
import * as useAuthHook from '@/hooks/useAuth';
import * as ticketsApi from '@/lib/api/tickets';
import * as commentsApi from '@/lib/api/comments';
import * as auditApi from '@/lib/api/audit';
import * as attachmentsApi from '@/lib/api/attachments';
import * as usersApi from '@/lib/api/users';
import type { TicketResponse } from '@/types/ticket.types';
import type { CommentResponse } from '@/types/comment.types';
import type { TicketAuditLogResponse } from '@/types/audit.types';

vi.mock('@/hooks/useAuth');
vi.mock('@/lib/api/tickets');
vi.mock('@/lib/api/comments');
vi.mock('@/lib/api/audit');
vi.mock('@/lib/api/attachments');
vi.mock('@/lib/api/users');
vi.mock('@/components/notifications/NotificationBell', () => ({
  NotificationBell: () => null,
}));
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

function createDeferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

function TicketSwitcherHarness({ nextTicketId }: { nextTicketId: number }) {
  const navigate = useNavigate();
  return (
    <button type="button" onClick={() => navigate(`/tickets/${nextTicketId}`)}>
      Switch to ticket {nextTicketId}
    </button>
  );
}

describe('TicketDetailPage — Conversation, Accessibility, State Resets & Dark Theme', () => {
  const customerOwner = {
    userId: 10,
    name: 'Jane Customer',
    email: 'jane@example.com',
    role: 'CUSTOMER' as const,
  };

  const adminUser = {
    userId: 99,
    name: 'Admin Root',
    email: 'admin@example.com',
    role: 'ADMIN' as const,
  };

  const ticketOne: TicketResponse = {
    id: 1,
    title: 'Cannot access billing portal',
    description: 'Receives 401 when opening invoices.',
    status: 'OPEN',
    category: 'PAYMENT',
    priority: 'HIGH',
    createdBy: 10,
    assignedTo: 20,
    createdAt: '2026-11-10T09:00:00Z',
    updatedAt: '2026-11-10T09:30:00Z',
  };

  const ticketTwo: TicketResponse = {
    id: 2,
    title: 'SSO certificate expired',
    description: 'Login loop after SAML assertion.',
    status: 'IN_PROGRESS',
    category: 'ACCOUNT_ACCESS',
    priority: 'MEDIUM',
    createdBy: 10,
    assignedTo: 20,
    createdAt: '2026-11-11T10:00:00Z',
    updatedAt: '2026-11-11T10:15:00Z',
  };

  const emptyAttachmentPage = {
    content: [],
    page: 0,
    size: 10,
    totalElements: 0,
    totalPages: 0,
    first: true,
    last: true,
  };

  const renderPage = (initialRoute = '/tickets/1', nextTicketId?: number) => {
    return render(
      <MemoryRouter initialEntries={[initialRoute]}>
        {nextTicketId !== undefined && <TicketSwitcherHarness nextTicketId={nextTicketId} />}
        <Routes>
          <Route path="/tickets/:id" element={<TicketDetailPage />} />
          <Route path="/tickets" element={<div>Tickets List Route</div>} />
        </Routes>
      </MemoryRouter>
    );
  };

  beforeEach(() => {
    vi.clearAllMocks();
    document.documentElement.classList.remove('dark');
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });
    vi.spyOn(attachmentsApi, 'getTicketAttachmentsApi').mockResolvedValue(emptyAttachmentPage);
    vi.spyOn(commentsApi, 'getTicketCommentsApi').mockResolvedValue([]);
    vi.spyOn(auditApi, 'getTicketAuditLogsApi').mockResolvedValue([]);
  });

  afterEach(() => {
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
    cleanup();
  });

  it('shows comment error alert instead of empty state and recovers via Retry', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue(ticketOne);

    const recoveredComment: CommentResponse = {
      id: 301,
      ticketId: 1,
      authorId: 20,
      authorName: 'Agent Alex',
      content: 'Investigating your billing session.',
      createdAt: '2026-11-10T10:00:00Z',
    };

    const getCommentsSpy = vi
      .spyOn(commentsApi, 'getTicketCommentsApi')
      .mockRejectedValueOnce({ status: 500, message: 'Comment service down' })
      .mockResolvedValueOnce([recoveredComment]);

    renderPage('/tickets/1');

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('Comment service down');
    });
    expect(screen.queryByText('No comments yet')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));

    await waitFor(() => {
      expect(getCommentsSpy).toHaveBeenCalledTimes(2);
      expect(screen.getByText('Investigating your billing session.')).toBeInTheDocument();
    });
  });

  it('shows audit error alert instead of empty state and recovers via Retry', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue(ticketOne);

    const recoveredLog: TicketAuditLogResponse = {
      id: 401,
      ticketId: 1,
      actorId: 10,
      actorName: 'Jane Customer',
      action: 'CREATED',
      oldValue: null,
      newValue: 'OPEN',
      createdAt: '2026-11-10T09:00:00Z',
    };

    const getAuditSpy = vi
      .spyOn(auditApi, 'getTicketAuditLogsApi')
      .mockRejectedValueOnce({ status: 500, message: 'Audit service unavailable' })
      .mockResolvedValueOnce([recoveredLog]);

    renderPage('/tickets/1');

    const auditTab = await screen.findByRole('tab', { name: /Audit Trail/i });
    fireEvent.click(auditTab);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('Audit service unavailable');
    });
    expect(screen.queryByText('No audit history found')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));

    await waitFor(() => {
      expect(getAuditSpy).toHaveBeenCalledTimes(2);
      expect(screen.getByText('CREATED')).toBeInTheDocument();
    });
  });

  it('resets comments, audit logs, errors, and active tab on ticket switch and ignores stale responses', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockImplementation(async (ticketId) =>
      ticketId === 2 ? ticketTwo : ticketOne
    );

    const deferredTicket1Comments = createDeferred<CommentResponse[]>();
    const deferredTicket1Audit = createDeferred<TicketAuditLogResponse[]>();

    vi.spyOn(commentsApi, 'getTicketCommentsApi').mockImplementation((ticketId) => {
      if (ticketId === 1) {
        return deferredTicket1Comments.promise;
      }
      return Promise.resolve([
        {
          id: 902,
          ticketId: 2,
          authorId: 20,
          authorName: 'Agent Alex',
          content: 'Ticket 2 fresh comment',
          createdAt: '2026-11-11T10:30:00Z',
        },
      ]);
    });

    vi.spyOn(auditApi, 'getTicketAuditLogsApi').mockImplementation((ticketId) => {
      if (ticketId === 1) {
        return deferredTicket1Audit.promise;
      }
      return Promise.resolve([
        {
          id: 802,
          ticketId: 2,
          actorId: 20,
          actorName: 'Agent Alex',
          action: 'ASSIGNED',
          oldValue: 'Unassigned',
          newValue: 'Agent Alex',
          createdAt: '2026-11-11T10:20:00Z',
        },
      ]);
    });

    renderPage('/tickets/1', 2);

    const auditTab = await screen.findByRole('tab', { name: /Audit Trail/i });
    fireEvent.click(auditTab);
    expect(auditTab).toHaveAttribute('aria-selected', 'true');

    // Switch to ticket #2 before ticket #1 comment/audit promises resolve
    fireEvent.click(screen.getByRole('button', { name: 'Switch to ticket 2' }));

    await waitFor(() => {
      expect(screen.getByText('SSO certificate expired')).toBeInTheDocument();
      // Active tab reset back to Discussion
      expect(screen.getByRole('tab', { name: /Discussion/i })).toHaveAttribute(
        'aria-selected',
        'true'
      );
      expect(screen.getByText('Ticket 2 fresh comment')).toBeInTheDocument();
    });

    // Late resolution / rejection from ticket #1 must be discarded
    deferredTicket1Comments.resolve([
      {
        id: 101,
        ticketId: 1,
        authorId: 10,
        authorName: 'Jane Customer',
        content: 'Stale ticket 1 comment',
        createdAt: '2026-11-10T09:10:00Z',
      },
    ]);
    deferredTicket1Audit.reject({ status: 500, message: 'Stale ticket 1 audit error' });

    await waitFor(() => {
      expect(screen.getByText('Ticket 2 fresh comment')).toBeInTheDocument();
      expect(screen.queryByText('Stale ticket 1 comment')).not.toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('tab', { name: /Audit Trail/i }));
    expect(screen.getByText('ASSIGNED')).toBeInTheDocument();
    expect(screen.queryByText('Stale ticket 1 audit error')).not.toBeInTheDocument();
  });

  it('implements WAI-ARIA tab attributes and Arrow/Home/End keyboard navigation', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue(ticketOne);

    renderPage('/tickets/1');

    const tablist = await screen.findByRole('tablist', { name: /Ticket workspace sections/i });
    expect(tablist).toBeInTheDocument();

    const discussionTab = screen.getByRole('tab', { name: /Discussion/i });
    const auditTab = screen.getByRole('tab', { name: /Audit Trail/i });
    const attachmentsTab = screen.getByRole('tab', { name: /Attachments/i });

    expect(discussionTab).toHaveAttribute('aria-selected', 'true');
    expect(discussionTab).toHaveAttribute('tabindex', '0');
    expect(auditTab).toHaveAttribute('aria-selected', 'false');
    expect(auditTab).toHaveAttribute('tabindex', '-1');
    expect(screen.getByRole('tabpanel')).toHaveAttribute('aria-labelledby', 'tab-comments');

    discussionTab.focus();
    fireEvent.keyDown(discussionTab, { key: 'ArrowRight' });
    expect(auditTab).toHaveAttribute('aria-selected', 'true');
    expect(auditTab).toHaveFocus();
    expect(screen.getByRole('tabpanel')).toHaveAttribute('aria-labelledby', 'tab-audit');

    fireEvent.keyDown(auditTab, { key: 'End' });
    expect(attachmentsTab).toHaveAttribute('aria-selected', 'true');
    expect(attachmentsTab).toHaveFocus();
    expect(screen.getByRole('tabpanel')).toHaveAttribute('aria-labelledby', 'tab-attachments');

    fireEvent.keyDown(attachmentsTab, { key: 'Home' });
    expect(discussionTab).toHaveAttribute('aria-selected', 'true');
    expect(discussionTab).toHaveFocus();

    fireEvent.keyDown(discussionTab, { key: 'ArrowLeft' });
    expect(attachmentsTab).toHaveAttribute('aria-selected', 'true');
    expect(attachmentsTab).toHaveFocus();
  });

  it('renders "Date unavailable" safely when ticket timestamps are invalid or missing', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue({
      ...ticketOne,
      createdAt: 'bad-created-date',
      updatedAt: '',
    });

    renderPage('/tickets/1');

    const fallbacks = await screen.findAllByText('Date unavailable');
    expect(fallbacks).toHaveLength(2);
  });

  it('applies dark theme styling classes across workspace sections', async () => {
    document.documentElement.classList.add('dark');
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue(ticketOne);

    const { container } = renderPage('/tickets/1');

    await waitFor(() => {
      expect(screen.getByText('Cannot access billing portal')).toBeInTheDocument();
    });

    expect(container.querySelector('.dark\\:bg-slate-900')).toBeInTheDocument();
    expect(container.querySelector('.dark\\:bg-slate-950\\/60')).toBeInTheDocument();
    expect(screen.getByText('Receives 401 when opening invoices.')).toHaveClass(
      'dark:text-slate-200'
    );
  });

  it('renders 404, 403, and generic error states with single Link navigation and Retry recovery', async () => {
    const getTicketSpy = vi
      .spyOn(ticketsApi, 'getTicketByIdApi')
      .mockRejectedValueOnce({ status: 404, message: 'Ticket missing' })
      .mockRejectedValueOnce({ status: 403, message: 'Forbidden ticket' })
      .mockRejectedValueOnce({ status: 503, message: 'Backend down' })
      .mockResolvedValueOnce(ticketOne);

    // 404 check (no button nested inside link)
    renderPage('/tickets/404');
    await waitFor(() => {
      expect(screen.getByText('Ticket Not Found')).toBeInTheDocument();
    });
    const link404 = screen.getByRole('link', { name: 'Return to Tickets' });
    expect(link404.querySelector('button')).toBeNull();
    cleanup();

    // 403 check
    renderPage('/tickets/403');
    await waitFor(() => {
      expect(screen.getByText('Access Denied')).toBeInTheDocument();
    });
    const link403 = screen.getByRole('link', { name: 'Return to Tickets' });
    expect(link403.querySelector('button')).toBeNull();
    cleanup();

    // Generic 503 error + Retry recovery
    renderPage('/tickets/1');
    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('Backend down');
    });
    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));

    await waitFor(() => {
      expect(getTicketSpy).toHaveBeenCalledTimes(4);
      expect(screen.getByText('Cannot access billing portal')).toBeInTheDocument();
    });
  });

  it('preserves Customer permission guards and Agent/Admin workflow controls without regression', async () => {
    vi.spyOn(ticketsApi, 'getTicketByIdApi').mockResolvedValue(ticketOne);
    vi.spyOn(usersApi, 'getAgentsApi').mockResolvedValue([
      {
        id: 20,
        name: 'Agent Alex',
        email: 'alex@example.com',
        role: 'AGENT',
      },
    ]);

    // Customer owner: sees Edit Ticket, does not see Assign Agent or Delete or Status transition
    renderPage('/tickets/1');
    await waitFor(() => {
      expect(screen.getByTestId('edit-ticket-button')).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /Assign Agent/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Delete$/i })).not.toBeInTheDocument();
    cleanup();

    // Admin: sees Assign Agent, Delete, StatusTransitionControl, and opens AssignAgentModal cleanly
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: adminUser,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    renderPage('/tickets/1');
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Assign Agent/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /^Delete$/i })).toBeInTheDocument();
      expect(screen.getByText('Start Work (In Progress)')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /Assign Agent/i }));
    await waitFor(() => {
      expect(screen.getByRole('dialog')).toBeInTheDocument();
      expect(screen.getByText('Assign Ticket #1')).toBeInTheDocument();
    });
  });
});
