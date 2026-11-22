import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { TicketDetailPage } from '@/pages/tickets/TicketDetailPage';
import * as useAuthHook from '@/hooks/useAuth';
import * as ticketsApi from '@/lib/api/tickets';
import * as commentsApi from '@/lib/api/comments';
import * as auditApi from '@/lib/api/audit';
import * as attachmentsApi from '@/lib/api/attachments';
import type { TicketResponse } from '@/types/ticket.types';

vi.mock('@/hooks/useAuth');
vi.mock('@/lib/api/tickets');
vi.mock('@/lib/api/comments');
vi.mock('@/lib/api/audit');
vi.mock('@/lib/api/attachments');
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

function renderPage(initialRoute = '/tickets/1') {
  return render(
    <MemoryRouter initialEntries={[initialRoute]}>
      <Routes>
        <Route path="/tickets/:id" element={<TicketDetailPage />} />
      </Routes>
    </MemoryRouter>
  );
}

describe('TicketDetailPage — Customer Edit Button Visibility and Guard', () => {
  const customerOwner = {
    userId: 5,
    name: 'Customer Five',
    email: 'customer5@example.com',
    role: 'CUSTOMER' as const,
  };

  const customerNonOwner = {
    userId: 99,
    name: 'Customer Other',
    email: 'other@example.com',
    role: 'CUSTOMER' as const,
  };

  const agentUser = {
    userId: 2,
    name: 'Agent Support',
    email: 'agent@example.com',
    role: 'AGENT' as const,
  };

  const adminUser = {
    userId: 1,
    name: 'Admin Boss',
    email: 'admin@example.com',
    role: 'ADMIN' as const,
  };

  const createBaseTicket = (status: TicketResponse['status']): TicketResponse => ({
    id: 1,
    title: 'Cannot access my account',
    description: 'Password reset link expired',
    status,
    category: 'ACCOUNT_ACCESS',
    priority: 'MEDIUM',
    createdBy: 5,
    assignedTo: 2,
    createdAt: '2026-11-01T10:00:00Z',
    updatedAt: '2026-11-01T10:00:00Z',
  });

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(commentsApi.getTicketCommentsApi).mockResolvedValue([]);
    vi.mocked(auditApi.getTicketAuditLogsApi).mockResolvedValue([]);
    vi.mocked(attachmentsApi.getTicketAttachmentsApi).mockResolvedValue({
      content: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 0,
      last: true,
      first: true,
    });
  });

  afterEach(() => {
    cleanup();
  });

  it('renders Edit button when user is owner CUSTOMER and ticket is OPEN', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('OPEN'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByTestId('edit-ticket-button')).toBeInTheDocument();
    });
  });

  it('renders Edit button when user is owner CUSTOMER and ticket is IN_PROGRESS', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('IN_PROGRESS'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByTestId('edit-ticket-button')).toBeInTheDocument();
    });
  });

  it('renders Edit button when user is owner CUSTOMER and ticket is RESOLVED', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('RESOLVED'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByTestId('edit-ticket-button')).toBeInTheDocument();
    });
  });

  it('hides Edit button when ticket is CLOSED even if user is owner CUSTOMER', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('CLOSED'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Cannot access my account')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('edit-ticket-button')).not.toBeInTheDocument();
  });

  it('hides Edit button when user is CUSTOMER but not the ticket owner', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerNonOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('OPEN'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Cannot access my account')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('edit-ticket-button')).not.toBeInTheDocument();
  });

  it('hides Edit button when user is AGENT even if assigned', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: agentUser,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('OPEN'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Cannot access my account')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('edit-ticket-button')).not.toBeInTheDocument();
  });

  it('hides Edit button when user is ADMIN', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: adminUser,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('OPEN'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('Cannot access my account')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('edit-ticket-button')).not.toBeInTheDocument();
  });

  it('opens EditTicketModal when Edit button is clicked by owner CUSTOMER', async () => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: customerOwner,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });

    vi.mocked(ticketsApi.getTicketByIdApi).mockResolvedValue(createBaseTicket('OPEN'));

    renderPage();

    await waitFor(() => {
      expect(screen.getByTestId('edit-ticket-button')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByTestId('edit-ticket-button'));

    await waitFor(() => {
      expect(screen.getByRole('dialog')).toBeInTheDocument();
      expect(screen.getByText('Edit Ticket #1')).toBeInTheDocument();
    });
  });
});
