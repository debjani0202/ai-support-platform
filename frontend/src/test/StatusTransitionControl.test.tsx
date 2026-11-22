import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { StatusTransitionControl } from '@/components/tickets/StatusTransitionControl';
import * as ticketsApi from '@/lib/api/tickets';
import { toast } from 'sonner';
import type { TicketResponse } from '@/types/ticket.types';

vi.mock('@/lib/api/tickets');
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

describe('StatusTransitionControl', () => {
  const baseTicket: TicketResponse = {
    id: 10,
    title: 'Customer Ticket Issue',
    description: 'Detailed description of ticket issue',
    status: 'OPEN',
    category: 'ACCOUNT_ACCESS',
    priority: 'MEDIUM',
    createdBy: 5,
    assignedTo: 2,
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  };

  const mockOnStatusUpdated = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  describe('Role-based visibility guards', () => {
    it('returns null and renders nothing when userRole is CUSTOMER', () => {
      const { container } = render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="CUSTOMER"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      expect(container.firstChild).toBeNull();
      expect(screen.queryByRole('button')).not.toBeInTheDocument();
    });

    it('returns null and renders nothing when userRole is undefined / unauthenticated', () => {
      const { container } = render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole={undefined}
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      expect(container.firstChild).toBeNull();
      expect(screen.queryByRole('button')).not.toBeInTheDocument();
    });

    it('returns null when userRole is an unrecognized role', () => {
      const { container } = render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="GUEST"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      expect(container.firstChild).toBeNull();
    });
  });

  describe('Forward status transitions for AGENT role', () => {
    it('renders "Start Work (In Progress)" for OPEN ticket and executes transition', async () => {
      const updatedTicket: TicketResponse = {
        ...baseTicket,
        status: 'IN_PROGRESS',
        updatedAt: '2026-11-20T10:05:00Z',
      };
      vi.spyOn(ticketsApi, 'updateTicketApi').mockResolvedValue(updatedTicket);

      render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /start work \(in progress\)/i });
      expect(button).toBeInTheDocument();

      fireEvent.click(button);

      await waitFor(() => {
        expect(ticketsApi.updateTicketApi).toHaveBeenCalledTimes(1);
        expect(ticketsApi.updateTicketApi).toHaveBeenCalledWith(10, {
          title: baseTicket.title,
          description: baseTicket.description,
          status: 'IN_PROGRESS',
          category: baseTicket.category,
          priority: baseTicket.priority,
        });
        expect(toast.success).toHaveBeenCalledWith('Status transitioned from OPEN to IN_PROGRESS.');
        expect(mockOnStatusUpdated).toHaveBeenCalledWith(updatedTicket);
      });
    });

    it('renders "Resolve Ticket" for IN_PROGRESS ticket and executes transition', async () => {
      const inProgressTicket: TicketResponse = {
        ...baseTicket,
        status: 'IN_PROGRESS',
      };
      const updatedTicket: TicketResponse = {
        ...inProgressTicket,
        status: 'RESOLVED',
        updatedAt: '2026-11-20T10:10:00Z',
      };
      vi.spyOn(ticketsApi, 'updateTicketApi').mockResolvedValue(updatedTicket);

      render(
        <StatusTransitionControl
          ticket={inProgressTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /resolve ticket/i });
      expect(button).toBeInTheDocument();

      fireEvent.click(button);

      await waitFor(() => {
        expect(ticketsApi.updateTicketApi).toHaveBeenCalledWith(10, {
          title: inProgressTicket.title,
          description: inProgressTicket.description,
          status: 'RESOLVED',
          category: inProgressTicket.category,
          priority: inProgressTicket.priority,
        });
        expect(toast.success).toHaveBeenCalledWith('Status transitioned from IN_PROGRESS to RESOLVED.');
        expect(mockOnStatusUpdated).toHaveBeenCalledWith(updatedTicket);
      });
    });

    it('renders "Close Ticket" for RESOLVED ticket and executes transition', async () => {
      const resolvedTicket: TicketResponse = {
        ...baseTicket,
        status: 'RESOLVED',
      };
      const updatedTicket: TicketResponse = {
        ...resolvedTicket,
        status: 'CLOSED',
        updatedAt: '2026-11-20T10:15:00Z',
      };
      vi.spyOn(ticketsApi, 'updateTicketApi').mockResolvedValue(updatedTicket);

      render(
        <StatusTransitionControl
          ticket={resolvedTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /close ticket/i });
      expect(button).toBeInTheDocument();

      fireEvent.click(button);

      await waitFor(() => {
        expect(ticketsApi.updateTicketApi).toHaveBeenCalledWith(10, {
          title: resolvedTicket.title,
          description: resolvedTicket.description,
          status: 'CLOSED',
          category: resolvedTicket.category,
          priority: resolvedTicket.priority,
        });
        expect(toast.success).toHaveBeenCalledWith('Status transitioned from RESOLVED to CLOSED.');
        expect(mockOnStatusUpdated).toHaveBeenCalledWith(updatedTicket);
      });
    });
  });

  describe('Forward status transitions for ADMIN role', () => {
    it('renders transition button and executes update for ADMIN role', async () => {
      const updatedTicket: TicketResponse = {
        ...baseTicket,
        status: 'IN_PROGRESS',
      };
      vi.spyOn(ticketsApi, 'updateTicketApi').mockResolvedValue(updatedTicket);

      render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="ADMIN"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /start work \(in progress\)/i });
      expect(button).toBeInTheDocument();

      fireEvent.click(button);

      await waitFor(() => {
        expect(ticketsApi.updateTicketApi).toHaveBeenCalledTimes(1);
        expect(mockOnStatusUpdated).toHaveBeenCalledWith(updatedTicket);
      });
    });
  });

  describe('Terminal state handling', () => {
    it('renders "Terminal State (Closed)" label and no transition buttons when status is CLOSED', () => {
      const closedTicket: TicketResponse = {
        ...baseTicket,
        status: 'CLOSED',
      };

      render(
        <StatusTransitionControl
          ticket={closedTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      expect(screen.getByText('Terminal State (Closed)')).toBeInTheDocument();
      expect(screen.queryByRole('button')).not.toBeInTheDocument();
    });
  });

  describe('Loading and error handling', () => {
    it('disables the button while status transition is in flight', async () => {
      let resolvePromise: (value: TicketResponse) => void = () => {};
      const pendingPromise = new Promise<TicketResponse>((resolve) => {
        resolvePromise = resolve;
      });
      vi.spyOn(ticketsApi, 'updateTicketApi').mockReturnValue(pendingPromise);

      render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /start work \(in progress\)/i });
      expect(button).toBeEnabled();

      fireEvent.click(button);

      // Button should be disabled during flight
      expect(button).toBeDisabled();

      // Resolve the API call
      resolvePromise({ ...baseTicket, status: 'IN_PROGRESS' });

      await waitFor(() => {
        expect(mockOnStatusUpdated).toHaveBeenCalled();
      });
    });

    it('displays error toast and does not call onStatusUpdated when API fails with server message', async () => {
      vi.spyOn(ticketsApi, 'updateTicketApi').mockRejectedValue({
        message: 'Invalid transition: ticket is already locked.',
      });

      render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /start work \(in progress\)/i });
      fireEvent.click(button);

      await waitFor(() => {
        expect(toast.error).toHaveBeenCalledWith('Invalid transition: ticket is already locked.');
        expect(mockOnStatusUpdated).not.toHaveBeenCalled();
      });
    });

    it('displays default fallback error toast when API fails without error message', async () => {
      vi.spyOn(ticketsApi, 'updateTicketApi').mockRejectedValue(new Error());

      render(
        <StatusTransitionControl
          ticket={baseTicket}
          userRole="AGENT"
          onStatusUpdated={mockOnStatusUpdated}
        />
      );

      const button = screen.getByRole('button', { name: /start work \(in progress\)/i });
      fireEvent.click(button);

      await waitFor(() => {
        expect(toast.error).toHaveBeenCalledWith('Status transition rejected by server.');
        expect(mockOnStatusUpdated).not.toHaveBeenCalled();
      });
    });
  });
});
