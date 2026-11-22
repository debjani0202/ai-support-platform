import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { EditTicketModal } from '@/components/tickets/EditTicketModal';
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

describe('EditTicketModal', () => {
  const baseTicket: TicketResponse = {
    id: 1,
    title: 'Original Title',
    description: 'Original detailed description of the issue',
    status: 'OPEN',
    category: 'ACCOUNT_ACCESS',
    priority: 'HIGH',
    createdBy: 5,
    assignedTo: 2,
    createdAt: '2026-11-01T10:00:00Z',
    updatedAt: '2026-11-01T10:00:00Z',
  };

  const mockOnClose = vi.fn();
  const mockOnUpdated = vi.fn();

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it('renders modal when isOpen is true and pre-fills title and description', () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByText('Edit Ticket #1')).toBeInTheDocument();

    const titleInput = screen.getByLabelText(/Title/i) as HTMLInputElement;
    const descriptionInput = screen.getByLabelText(/Description/i) as HTMLTextAreaElement;

    expect(titleInput.value).toBe('Original Title');
    expect(descriptionInput.value).toBe('Original detailed description of the issue');
  });

  it('does not render modal when isOpen is false', () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={false}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByText('Edit Ticket #1')).not.toBeInTheDocument();
  });

  it('returns null and does not render if ticket status is CLOSED', () => {
    const closedTicket: TicketResponse = {
      ...baseTicket,
      status: 'CLOSED',
    };

    render(
      <EditTicketModal
        ticket={closedTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.queryByText('Edit Ticket #1')).not.toBeInTheDocument();
  });

  it('validates required title and displays error when title is empty or whitespace only', async () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    fireEvent.change(titleInput, { target: { value: '   ' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Title is required')).toBeInTheDocument();
    expect(ticketsApi.updateTicketApi).not.toHaveBeenCalled();
  });

  it('validates maximum title length and displays error when exceeding 255 characters', async () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    fireEvent.change(titleInput, { target: { value: 'a'.repeat(256) } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Title must not exceed 255 characters')).toBeInTheDocument();
    expect(ticketsApi.updateTicketApi).not.toHaveBeenCalled();
  });

  it('validates required description and displays error when description is empty or whitespace only', async () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const descInput = screen.getByLabelText(/Description/i);
    fireEvent.change(descInput, { target: { value: '   ' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Description is required')).toBeInTheDocument();
    expect(ticketsApi.updateTicketApi).not.toHaveBeenCalled();
  });

  it('validates maximum description length and displays error when exceeding 10000 characters', async () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const descInput = screen.getByLabelText(/Description/i);
    fireEvent.change(descInput, { target: { value: 'a'.repeat(10001) } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    expect(await screen.findByText('Description must not exceed 10000 characters')).toBeInTheDocument();
    expect(ticketsApi.updateTicketApi).not.toHaveBeenCalled();
  });

  it('accepts short description (< 10 characters) as long as non-blank', async () => {
    const updatedTicket: TicketResponse = {
      ...baseTicket,
      title: 'Valid Title',
      description: 'Short',
    };
    vi.mocked(ticketsApi.updateTicketApi).mockResolvedValue(updatedTicket);

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    const descInput = screen.getByLabelText(/Description/i);
    fireEvent.change(titleInput, { target: { value: 'Valid Title' } });
    fireEvent.change(descInput, { target: { value: 'Short' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(ticketsApi.updateTicketApi).toHaveBeenCalledTimes(1);
      expect(mockOnUpdated).toHaveBeenCalledWith(updatedTicket);
    });
  });

  it('preserves status, priority, and category in payload when submitting', async () => {
    const updatedTicket: TicketResponse = {
      ...baseTicket,
      title: 'New Title',
      description: 'New Description',
    };
    vi.mocked(ticketsApi.updateTicketApi).mockResolvedValue(updatedTicket);

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    const descInput = screen.getByLabelText(/Description/i);
    fireEvent.change(titleInput, { target: { value: 'New Title' } });
    fireEvent.change(descInput, { target: { value: 'New Description' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(ticketsApi.updateTicketApi).toHaveBeenCalledWith(1, {
        title: 'New Title',
        description: 'New Description',
        status: 'OPEN',
        priority: 'HIGH',
        category: 'ACCOUNT_ACCESS',
      });
    });
  });

  it('preserves undefined category in payload when ticket category is null', async () => {
    const ticketWithNullCategory: TicketResponse = {
      ...baseTicket,
      category: null,
      status: 'IN_PROGRESS',
      priority: 'LOW',
    };
    const updatedTicket: TicketResponse = {
      ...ticketWithNullCategory,
      title: 'Updated Title',
      description: 'Updated Description',
    };
    vi.mocked(ticketsApi.updateTicketApi).mockResolvedValue(updatedTicket);

    render(
      <EditTicketModal
        ticket={ticketWithNullCategory}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    const descInput = screen.getByLabelText(/Description/i);
    fireEvent.change(titleInput, { target: { value: 'Updated Title' } });
    fireEvent.change(descInput, { target: { value: 'Updated Description' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(ticketsApi.updateTicketApi).toHaveBeenCalledWith(1, {
        title: 'Updated Title',
        description: 'Updated Description',
        status: 'IN_PROGRESS',
        priority: 'LOW',
        category: undefined,
      });
    });
  });

  it('prevents duplicate submissions and disables submit button while request is in-flight', async () => {
    let resolvePromise: (value: TicketResponse) => void;
    const pendingPromise = new Promise<TicketResponse>((res) => {
      resolvePromise = res;
    });
    vi.mocked(ticketsApi.updateTicketApi).mockReturnValue(pendingPromise);

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(submitBtn).toBeDisabled();
    });

    // Attempting a second click while in-flight
    fireEvent.click(submitBtn);
    expect(ticketsApi.updateTicketApi).toHaveBeenCalledTimes(1);

    // Resolve the promise
    const updatedTicket: TicketResponse = { ...baseTicket, title: 'Resolved' };
    resolvePromise!(updatedTicket);

    await waitFor(() => {
      expect(mockOnUpdated).toHaveBeenCalledWith(updatedTicket);
      expect(mockOnClose).toHaveBeenCalled();
    });
  });

  it('handles successful update by notifying toast, calling onUpdated and onClose', async () => {
    const updatedTicket: TicketResponse = {
      ...baseTicket,
      title: 'Fresh Title',
      description: 'Fresh Description',
    };
    vi.mocked(ticketsApi.updateTicketApi).mockResolvedValue(updatedTicket);

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const titleInput = screen.getByLabelText(/Title/i);
    fireEvent.change(titleInput, { target: { value: 'Fresh Title' } });

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(toast.success).toHaveBeenCalledWith('Ticket #1 updated successfully.');
      expect(mockOnUpdated).toHaveBeenCalledWith(updatedTicket);
      expect(mockOnClose).toHaveBeenCalledTimes(1);
    });
  });

  it('displays 403 forbidden error message when backend rejects update', async () => {
    vi.mocked(ticketsApi.updateTicketApi).mockRejectedValue({
      status: 403,
      message: 'You are not authorized to edit this ticket.',
    });

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('You are not authorized to edit this ticket.');
    });

    expect(mockOnUpdated).not.toHaveBeenCalled();
    expect(mockOnClose).not.toHaveBeenCalled();
  });

  it('displays 400 bad request error message when backend rejects payload', async () => {
    vi.mocked(ticketsApi.updateTicketApi).mockRejectedValue({
      status: 400,
      message: 'Title must not be empty.',
    });

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('Title must not be empty.');
    });

    expect(mockOnUpdated).not.toHaveBeenCalled();
    expect(mockOnClose).not.toHaveBeenCalled();
  });

  it('displays generic error message on unknown/server errors', async () => {
    vi.mocked(ticketsApi.updateTicketApi).mockRejectedValue({
      status: 500,
    });

    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const submitBtn = screen.getByRole('button', { name: /Save Changes/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('An error occurred while updating the ticket.');
    });

    expect(mockOnUpdated).not.toHaveBeenCalled();
    expect(mockOnClose).not.toHaveBeenCalled();
  });

  it('invokes onClose when Cancel button is clicked', () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const cancelBtn = screen.getByRole('button', { name: /Cancel/i });
    fireEvent.click(cancelBtn);

    expect(mockOnClose).toHaveBeenCalledTimes(1);
  });

  it('invokes onClose when Close icon button is clicked', () => {
    render(
      <EditTicketModal
        ticket={baseTicket}
        isOpen={true}
        onClose={mockOnClose}
        onUpdated={mockOnUpdated}
      />
    );

    const closeBtn = screen.getByLabelText('Close');
    fireEvent.click(closeBtn);

    expect(mockOnClose).toHaveBeenCalledTimes(1);
  });
});
