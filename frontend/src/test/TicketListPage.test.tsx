import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { TicketListPage } from '@/pages/tickets/TicketListPage';
import * as useAuthHook from '@/hooks/useAuth';
import * as ticketsApi from '@/lib/api/tickets';
import type { TicketResponse } from '@/types/ticket.types';
import type { PageResponse } from '@/types/api.types';

const mockNavigate = vi.fn();
vi.mock('react-router-dom', async () => {
  const actual = await vi.importActual('react-router-dom');
  return {
    ...actual,
    useNavigate: () => mockNavigate,
  };
});

vi.mock('@/hooks/useAuth');
vi.mock('@/lib/api/tickets');
vi.mock('@/components/layout/AppNavbar', () => ({
  AppNavbar: () => <div data-testid="mock-navbar" />,
}));

describe('TicketListPage', () => {
  const mockAgentUser = {
    userId: 2,
    name: 'Agent Support',
    email: 'agent@support.ai',
    role: 'AGENT' as const,
  };

  const mockAdminUser = {
    userId: 1,
    name: 'Admin User',
    email: 'admin@support.ai',
    role: 'ADMIN' as const,
  };

  const mockCustomerUser = {
    userId: 5,
    name: 'Customer Five',
    email: 'customer5@example.com',
    role: 'CUSTOMER' as const,
  };

  const mockTicket: TicketResponse = {
    id: 6,
    title: 'Cannot access payment gateway',
    description: 'Encountering 500 error when submitting card details.',
    status: 'OPEN',
    category: 'PAYMENT',
    priority: 'HIGH',
    createdBy: 5,
    assignedTo: 2,
    createdAt: '2026-11-20T08:00:00Z',
    updatedAt: '2026-11-20T08:00:00Z',
  };

  const createMockPage = (
    tickets: TicketResponse[] = [],
    page = 0,
    size = 10,
    totalElements = tickets.length
  ): PageResponse<TicketResponse> => ({
    content: tickets,
    page,
    size,
    totalElements,
    totalPages: Math.ceil(totalElements / size) || 1,
    first: page === 0,
    last: (page + 1) * size >= totalElements,
  });

  const setupAuth = (user: { userId: number; name: string; email: string; role: 'AGENT' | 'ADMIN' | 'CUSTOMER' }) => {
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user,
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      token: 'mock-token',
    });
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  describe('Role-based headers and UI layout', () => {
    it('renders "My Assigned Tickets" heading and subtitle for AGENT role', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByRole('heading', { level: 1, name: /my assigned tickets/i })).toBeInTheDocument();
      expect(screen.getByText('Manage work queue and tickets assigned to you')).toBeInTheDocument();
      expect(screen.queryByPlaceholderText('Agent ID...')).not.toBeInTheDocument();
    });

    it('renders "All Support Tickets" heading and Agent ID filter input for ADMIN role', async () => {
      setupAuth(mockAdminUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByRole('heading', { level: 1, name: /all support tickets/i })).toBeInTheDocument();
      expect(screen.getByText('Global ticket management and operational monitoring')).toBeInTheDocument();
      expect(screen.getByPlaceholderText('Agent ID...')).toBeInTheDocument();
    });

    it('renders "My Support Tickets" heading and subtitle for CUSTOMER role', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByRole('heading', { level: 1, name: /my support tickets/i })).toBeInTheDocument();
      expect(screen.getByText('View and monitor tickets submitted by your account')).toBeInTheDocument();
      expect(screen.queryByPlaceholderText('Agent ID...')).not.toBeInTheDocument();
    });
  });

  describe('Ticket fetching, rendering, and navigation for AGENT', () => {
    it('fetches tickets on mount with undefined assignedAgentId for AGENT and renders ticket data', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(1);
        expect(ticketsApi.getTicketsApi).toHaveBeenCalledWith(
          expect.objectContaining({
            page: 0,
            size: 10,
            sortBy: 'createdAt',
            direction: 'desc',
            assignedAgentId: undefined,
          })
        );
      });

      expect(await screen.findByText('#6')).toBeInTheDocument();
      expect(screen.getByText('Cannot access payment gateway')).toBeInTheDocument();
      expect(screen.getByText('Agent #2')).toBeInTheDocument();
    });

    it('navigates to ticket details page when a ticket row is clicked', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      const ticketTitleCell = await screen.findByText('Cannot access payment gateway');
      const ticketRow = ticketTitleCell.closest('tr')!;
      fireEvent.click(ticketRow);

      expect(mockNavigate).toHaveBeenCalledWith('/tickets/6');
    });

    it('renders unassigned badge when ticket has no assigned agent', async () => {
      setupAuth(mockAgentUser);
      const unassignedTicket: TicketResponse = {
        ...mockTicket,
        id: 7,
        assignedTo: null,
      };
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([unassignedTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('Unassigned')).toBeInTheDocument();
    });
  });

  describe('Empty states', () => {
    it('renders agent empty queue message when no tickets are in the queue', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([], 0, 10, 0));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('No tickets found')).toBeInTheDocument();
      expect(screen.getByText('There are currently no tickets in this queue.')).toBeInTheDocument();
    });

    it('renders customer empty queue message when customer has not submitted tickets', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([], 0, 10, 0));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('No tickets found')).toBeInTheDocument();
      expect(screen.getByText('You have not submitted any support tickets yet.')).toBeInTheDocument();
    });
  });

  describe('Sorting and filter interactions', () => {
    it('updates sort direction or field and refetches tickets when table header is clicked', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      await screen.findByText('#6');
      expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(1);

      // Click on Status column header to sort by status
      const statusHeader = screen.getByText('Status').closest('th')!;
      fireEvent.click(statusHeader);

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenCalledWith(
          expect.objectContaining({
            sortBy: 'status',
            direction: 'desc',
          })
        );
      });
    });
  });

  describe('Error handling and retry', () => {
    it('displays error banner and allows retry when API request fails', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi')
        .mockRejectedValueOnce({ message: 'Database connection failed' })
        .mockResolvedValueOnce(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('Database connection failed')).toBeInTheDocument();

      const retryButton = screen.getByRole('button', { name: /retry/i });
      fireEvent.click(retryButton);

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(2);
      });

      expect(await screen.findByText('Cannot access payment gateway')).toBeInTheDocument();
    });
  });
});
