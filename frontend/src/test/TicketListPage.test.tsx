import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { TicketListPage } from '@/pages/tickets/TicketListPage';
import { ThemeProvider } from '@/context/ThemeContext';
import * as useAuthHook from '@/hooks/useAuth';
import * as ticketsApi from '@/lib/api/tickets';
import type { TicketResponse } from '@/types/ticket.types';
import type { PageResponse } from '@/types/api.types';

vi.mock('@/hooks/useAuth');
vi.mock('@/lib/api/tickets');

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

  const secondTicket: TicketResponse = {
    id: 12,
    title: 'Invoice download returns 404',
    description: 'Unable to export monthly PDF.',
    status: 'IN_PROGRESS',
    category: 'TECHNICAL_ISSUE',
    priority: 'URGENT',
    createdBy: 5,
    assignedTo: null,
    createdAt: '2026-11-21T09:30:00Z',
    updatedAt: '2026-11-21T09:30:00Z',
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
    totalPages: totalElements === 0 ? 0 : Math.ceil(totalElements / size),
    first: page === 0,
    last: totalElements === 0 || (page + 1) * size >= totalElements,
  });

  const setupAuth = (user: {
    userId: number;
    name: string;
    email: string;
    role: 'AGENT' | 'ADMIN' | 'CUSTOMER';
  }) => {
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
    localStorage.removeItem('ai_support_theme_preference');
    document.documentElement.classList.remove('dark');
  });

  afterEach(() => {
    cleanup();
  });

  describe('1. Role-based headers, visibility guards, and UI layout', () => {
    it('renders "My Support Tickets" and customer-only Submit Ticket action for CUSTOMER', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(
        await screen.findByRole('heading', { level: 1, name: /my support tickets/i })
      ).toBeInTheDocument();
      expect(
        screen.getByText('View and monitor tickets submitted by your account')
      ).toBeInTheDocument();
      expect(screen.getByRole('link', { name: /submit ticket/i })).toHaveAttribute(
        'href',
        '/tickets/new'
      );
      expect(screen.queryByPlaceholderText('Agent ID...')).not.toBeInTheDocument();
    });

    it('renders "My Assigned Tickets" and hides customer-only Submit Ticket action for AGENT', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(
        await screen.findByRole('heading', { level: 1, name: /my assigned tickets/i })
      ).toBeInTheDocument();
      expect(
        screen.getByText('Manage work queue and tickets assigned to you')
      ).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: /submit ticket/i })).not.toBeInTheDocument();
      expect(screen.queryByPlaceholderText('Agent ID...')).not.toBeInTheDocument();
    });

    it('renders "All Support Tickets", Agent ID filter, and hides Submit Ticket for ADMIN', async () => {
      setupAuth(mockAdminUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(
        await screen.findByRole('heading', { level: 1, name: /all support tickets/i })
      ).toBeInTheDocument();
      expect(
        screen.getByText('Global ticket management and operational monitoring')
      ).toBeInTheDocument();
      expect(screen.getByLabelText('Filter by assigned agent ID')).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: /submit ticket/i })).not.toBeInTheDocument();
    });
  });

  describe('2. Customer ticket listing, mobile cards, and accessible link navigation', () => {
    it('fetches scoped tickets and renders desktop table rows with semantic Links', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter initialEntries={['/tickets']}>
          <Routes>
            <Route path="/tickets" element={<TicketListPage />} />
            <Route path="/tickets/:id" element={<div>Ticket Detail Destination</div>} />
          </Routes>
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

      const table = await screen.findByRole('table', { name: 'Support tickets' });
      expect(within(table).getByText('#6')).toBeInTheDocument();
      expect(within(table).getByText('Agent #2')).toBeInTheDocument();

      const ticketLink = within(table).getByRole('link', {
        name: 'Cannot access payment gateway',
      });
      expect(ticketLink).toHaveAttribute('href', '/tickets/6');

      // Activate semantic link navigation
      fireEvent.click(ticketLink);
      expect(await screen.findByText('Ticket Detail Destination')).toBeInTheDocument();
    });

    it('renders mobile ticket cards with ID, badges, assigned status, and View details link', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(
        createMockPage([mockTicket, secondTicket])
      );

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      const mobileList = await screen.findByTestId('mobile-ticket-list');
      expect(within(mobileList).getByText('#6')).toBeInTheDocument();
      expect(within(mobileList).getByText('#12')).toBeInTheDocument();
      expect(within(mobileList).getByText('Cannot access payment gateway')).toBeInTheDocument();
      expect(within(mobileList).getByText('Unassigned')).toBeInTheDocument();
      expect(within(mobileList).getByText('Urgent')).toBeInTheDocument();
      expect(within(mobileList).getByText('Technical Issue')).toBeInTheDocument();

      const detailLink = within(mobileList).getByRole('link', {
        name: 'View details for ticket #12',
      });
      expect(detailLink).toHaveAttribute('href', '/tickets/12');
    });
  });

  describe('3. Empty states with role-specific actions', () => {
    it('shows customer empty state and "Submit your first ticket" link for CUSTOMER', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([], 0, 10, 0));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('No tickets found')).toBeInTheDocument();
      expect(
        screen.getByText('You have not submitted any support tickets yet.')
      ).toBeInTheDocument();
      expect(
        screen.getByRole('link', { name: 'Submit your first ticket' })
      ).toHaveAttribute('href', '/tickets/new');
    });

    it('hides "Submit your first ticket" for AGENT and ADMIN when queue is empty', async () => {
      setupAuth(mockAgentUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([], 0, 10, 0));

      const { rerender } = render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('No tickets found')).toBeInTheDocument();
      expect(screen.getByText('There are currently no tickets in this queue.')).toBeInTheDocument();
      expect(
        screen.queryByRole('link', { name: 'Submit your first ticket' })
      ).not.toBeInTheDocument();

      setupAuth(mockAdminUser);
      rerender(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(
        screen.queryByRole('link', { name: 'Submit your first ticket' })
      ).not.toBeInTheDocument();
    });
  });

  describe('4. Search debounce, filters, sorting, and pagination', () => {
    it('debounces search input by 300ms and sends trimmed search query', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      await screen.findByRole('table', { name: 'Support tickets' });
      expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(1);

      const searchInput = screen.getByLabelText('Search tickets');
      fireEvent.change(searchInput, { target: { value: '  gateway  ' } });

      // Should not query immediately before 300ms debounce elapses
      expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(1);

      await waitFor(
        () => {
          expect(ticketsApi.getTicketsApi).toHaveBeenCalledWith(
            expect.objectContaining({
              search: 'gateway',
              page: 0,
            })
          );
        },
        { timeout: 1000 }
      );
    });

    it('applies status, priority, and category filters and clears all filters on reset', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      await screen.findByRole('table', { name: 'Support tickets' });

      fireEvent.change(screen.getByLabelText('Filter by status'), {
        target: { value: 'IN_PROGRESS' },
      });
      fireEvent.change(screen.getByLabelText('Filter by priority'), {
        target: { value: 'URGENT' },
      });
      fireEvent.change(screen.getByLabelText('Filter by category'), {
        target: { value: 'PAYMENT' },
      });

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenLastCalledWith(
          expect.objectContaining({
            status: 'IN_PROGRESS',
            priority: 'URGENT',
            category: 'PAYMENT',
            page: 0,
          })
        );
      });

      const clearBtn = screen.getByRole('button', { name: 'Clear all filters' });
      fireEvent.click(clearBtn);

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenLastCalledWith(
          expect.objectContaining({
            status: undefined,
            priority: undefined,
            category: undefined,
            search: undefined,
          })
        );
      });
    });

    it('toggles accessible sort headers with aria-sort and refetches tickets', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      await screen.findByRole('table', { name: 'Support tickets' });

      const statusSortButton = screen.getByRole('button', { name: 'Status' });
      const statusTh = statusSortButton.closest('th')!;
      expect(statusTh).toHaveAttribute('aria-sort', 'none');

      const createdTh = screen.getByRole('button', { name: 'Created' }).closest('th')!;
      expect(createdTh).toHaveAttribute('aria-sort', 'descending');

      // Click Status button -> sortBy: 'status', direction: 'desc'
      fireEvent.click(statusSortButton);
      await waitFor(() => {
        expect(statusTh).toHaveAttribute('aria-sort', 'descending');
        expect(ticketsApi.getTicketsApi).toHaveBeenLastCalledWith(
          expect.objectContaining({ sortBy: 'status', direction: 'desc' })
        );
      });

      // Click Status again -> toggles to 'asc'
      fireEvent.click(statusSortButton);
      await waitFor(() => {
        expect(statusTh).toHaveAttribute('aria-sort', 'ascending');
        expect(ticketsApi.getTicketsApi).toHaveBeenLastCalledWith(
          expect.objectContaining({ sortBy: 'status', direction: 'asc' })
        );
      });
    });

    it('handles pagination navigation and rows-per-page size selection', async () => {
      setupAuth(mockCustomerUser);
      const getTicketsSpy = vi
        .spyOn(ticketsApi, 'getTicketsApi')
        .mockResolvedValueOnce(createMockPage([mockTicket], 0, 10, 25))
        .mockResolvedValueOnce(createMockPage([secondTicket], 1, 10, 25))
        .mockResolvedValueOnce(createMockPage([mockTicket], 0, 20, 25));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      expect(await screen.findByText('Page 1 of 3')).toBeInTheDocument();
      const prevBtn = screen.getByRole('button', { name: 'Previous page' });
      const nextBtn = screen.getByRole('button', { name: 'Next page' });
      expect(prevBtn).toBeDisabled();
      expect(nextBtn).toBeEnabled();

      // Go to page 2
      fireEvent.click(nextBtn);
      await waitFor(() => {
        expect(getTicketsSpy).toHaveBeenCalledWith(expect.objectContaining({ page: 1, size: 10 }));
      });
      expect(await screen.findByText('Page 2 of 3')).toBeInTheDocument();

      // Change page size to 20 -> resets to page 0
      fireEvent.change(screen.getByLabelText('Rows per page'), { target: { value: '20' } });
      await waitFor(() => {
        expect(getTicketsSpy).toHaveBeenCalledWith(expect.objectContaining({ page: 0, size: 20 }));
      });
    });
  });

  describe('5. Error recovery, stale-response protection, invalid timestamps, and dark theme', () => {
    it('announces API errors with role="alert" and recovers on Retry', async () => {
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi')
        .mockRejectedValueOnce({ message: 'Database connection failed' })
        .mockResolvedValueOnce(createMockPage([mockTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      const alert = await screen.findByRole('alert');
      expect(within(alert).getByText('Database connection failed')).toBeInTheDocument();

      fireEvent.click(screen.getByRole('button', { name: /retry/i }));

      await waitFor(() => {
        expect(ticketsApi.getTicketsApi).toHaveBeenCalledTimes(2);
      });

      const table = await screen.findByRole('table', { name: 'Support tickets' });
      expect(within(table).getByText('Cannot access payment gateway')).toBeInTheDocument();
    });

    it('discards stale out-of-order responses when newer filter requests resolve first', async () => {
      setupAuth(mockCustomerUser);

      let resolveFirst!: (val: PageResponse<TicketResponse>) => void;
      const firstPromise = new Promise<PageResponse<TicketResponse>>((resolve) => {
        resolveFirst = resolve;
      });

      vi.spyOn(ticketsApi, 'getTicketsApi')
        .mockReturnValueOnce(firstPromise)
        .mockResolvedValueOnce(createMockPage([secondTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      // Immediately change status filter before initial request resolves
      fireEvent.change(screen.getByLabelText('Filter by status'), {
        target: { value: 'IN_PROGRESS' },
      });

      const table = await screen.findByRole('table', { name: 'Support tickets' });
      expect(within(table).getByText('Invoice download returns 404')).toBeInTheDocument();

      // Now resolve the older stale request; UI must NOT revert to mockTicket
      resolveFirst(createMockPage([mockTicket]));

      await waitFor(() => {
        expect(within(table).getByText('Invoice download returns 404')).toBeInTheDocument();
        expect(within(table).queryByText('Cannot access payment gateway')).not.toBeInTheDocument();
      });
    });

    it('renders safely without crashing when ticket createdAt timestamp is invalid', async () => {
      setupAuth(mockCustomerUser);
      const malformedTicket: TicketResponse = {
        ...mockTicket,
        id: 99,
        createdAt: 'not-a-valid-date',
      };
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([malformedTicket]));

      render(
        <MemoryRouter>
          <TicketListPage />
        </MemoryRouter>
      );

      const table = await screen.findByRole('table', { name: 'Support tickets' });
      expect(within(table).getByText('#99')).toBeInTheDocument();
      expect(within(table).getByText('not-a-valid-date')).toBeInTheDocument();
    });

    it('renders cleanly in dark theme under ThemeProvider', async () => {
      localStorage.setItem('ai_support_theme_preference', 'dark');
      setupAuth(mockCustomerUser);
      vi.spyOn(ticketsApi, 'getTicketsApi').mockResolvedValue(createMockPage([mockTicket]));

      render(
        <ThemeProvider>
          <MemoryRouter>
            <TicketListPage />
          </MemoryRouter>
        </ThemeProvider>
      );

      expect(document.documentElement.classList.contains('dark')).toBe(true);
      const heading = await screen.findByRole('heading', {
        level: 1,
        name: /my support tickets/i,
      });
      expect(heading.className).toContain('dark:text-slate-100');
      expect(screen.getByLabelText('Search tickets').className).toContain('dark:bg-slate-950/60');
    });
  });
});
