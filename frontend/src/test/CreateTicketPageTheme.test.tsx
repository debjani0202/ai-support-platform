import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { CreateTicketPage } from '@/pages/tickets/CreateTicketPage';
import * as ticketsApi from '@/lib/api/tickets';
import * as useAuthHook from '@/hooks/useAuth';
import type { TicketResponse } from '@/types/ticket.types';

vi.mock('@/lib/api/tickets');
vi.mock('@/hooks/useAuth');
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

describe('CreateTicketPage — Dark Theme & Submission', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    document.documentElement.classList.remove('dark');
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: {
        userId: 10,
        name: 'Jane Customer',
        email: 'jane@example.com',
        role: 'CUSTOMER',
      },
      refreshSession: vi.fn(),
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSessionToken: vi.fn(),
      token: 'jwt-token',
    } as unknown as ReturnType<typeof useAuthHook.useAuth>);
  });

  afterEach(() => {
    document.documentElement.classList.remove('dark');
    vi.restoreAllMocks();
    cleanup();
  });

  const renderPage = () => {
    return render(
      <MemoryRouter initialEntries={['/tickets/new']}>
        <Routes>
          <Route path="/tickets/new" element={<CreateTicketPage />} />
          <Route path="/tickets/:id" element={<div>Created Ticket Target</div>} />
          <Route path="/tickets" element={<div>Tickets List Target</div>} />
        </Routes>
      </MemoryRouter>
    );
  };

  it('applies dark theme classes to headings, selects, textarea, and AI info callouts', () => {
    document.documentElement.classList.add('dark');

    const { container } = renderPage();

    expect(screen.getByRole('heading', { name: 'Submit New Support Ticket' })).toHaveClass(
      'dark:text-slate-100'
    );
    expect(screen.getByLabelText(/Priority Level/i)).toHaveClass(
      'dark:bg-slate-900',
      'dark:text-slate-100',
      'dark:border-slate-700'
    );
    expect(screen.getByLabelText(/Category \(Optional\)/i)).toHaveClass(
      'dark:bg-slate-900',
      'dark:text-slate-100',
      'dark:border-slate-700'
    );
    expect(screen.getByLabelText(/Detailed Description/i)).toHaveClass(
      'dark:bg-slate-900',
      'dark:text-slate-100',
      'dark:border-slate-700'
    );
    expect(container.querySelector('.dark\\:bg-indigo-950\\/40')).toBeInTheDocument();
  });

  it('renders role="alert" generalError banner on API failure and creates ticket cleanly on retry', async () => {
    const createdTicket: TicketResponse = {
      id: 42,
      title: 'Payment gateway timeout',
      description: 'Getting HTTP 504 when confirming card payment.',
      status: 'OPEN',
      category: 'PAYMENT',
      priority: 'HIGH',
      createdBy: 10,
      assignedTo: null,
      createdAt: '2026-12-01T08:00:00Z',
      updatedAt: '2026-12-01T08:00:00Z',
    };

    const createSpy = vi
      .spyOn(ticketsApi, 'createTicketApi')
      .mockRejectedValueOnce({ message: 'Unable to reach AI pipeline' })
      .mockResolvedValueOnce(createdTicket);

    renderPage();

    fireEvent.change(screen.getByLabelText(/Ticket Title/i), {
      target: { value: 'Payment gateway timeout' },
    });
    fireEvent.change(screen.getByLabelText(/Priority Level/i), {
      target: { value: 'HIGH' },
    });
    fireEvent.change(screen.getByLabelText(/Detailed Description/i), {
      target: { value: 'Getting HTTP 504 when confirming card payment.' },
    });

    fireEvent.click(screen.getByRole('button', { name: 'Create Ticket' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Unable to reach AI pipeline');
    expect(alert).toHaveClass('dark:bg-rose-950/40');

    fireEvent.click(screen.getByRole('button', { name: 'Create Ticket' }));

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledTimes(2);
      expect(createSpy).toHaveBeenLastCalledWith({
        title: 'Payment gateway timeout',
        description: 'Getting HTTP 504 when confirming card payment.',
        priority: 'HIGH',
        category: null,
      });
      expect(screen.getByText('Created Ticket Target')).toBeInTheDocument();
    });
  });
});
