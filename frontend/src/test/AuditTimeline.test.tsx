import { describe, expect, it, afterEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent } from '@testing-library/react';
import { AuditTimeline } from '@/components/tickets/AuditTimeline';
import type { TicketAuditLogResponse } from '@/types/audit.types';

describe('AuditTimeline', () => {
  afterEach(() => {
    cleanup();
  });

  it('renders loading skeleton when isLoading is true', () => {
    render(<AuditTimeline logs={[]} isLoading={true} />);
    expect(screen.getByLabelText('Loading audit history')).toBeInTheDocument();
  });

  it('renders accessible error banner with Retry action instead of empty state when error is set', () => {
    const onRetry = vi.fn();
    render(
      <AuditTimeline
        logs={[]}
        isLoading={false}
        error="Failed to load audit trail."
        onRetry={onRetry}
      />
    );

    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Failed to load audit trail.');
    expect(screen.queryByText('No audit history found')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it('renders empty state when loaded with zero logs and no error', () => {
    render(<AuditTimeline logs={[]} isLoading={false} />);
    expect(screen.getByText('No audit history found')).toBeInTheDocument();
  });

  it('renders audit entries, old->new diffs, dark classes, and "Date unavailable" for invalid dates', () => {
    const logs: TicketAuditLogResponse[] = [
      {
        id: 1,
        ticketId: 5,
        actorId: 10,
        actorName: 'Jane Customer',
        action: 'CREATED',
        oldValue: null,
        newValue: 'OPEN',
        createdAt: '2026-11-20T10:00:00Z',
      },
      {
        id: 2,
        ticketId: 5,
        actorId: 22,
        actorName: 'Agent Alex',
        action: 'STATUS_CHANGED',
        oldValue: 'OPEN',
        newValue: 'IN_PROGRESS',
        createdAt: 'invalid-timestamp',
      },
    ];

    const { container } = render(<AuditTimeline logs={logs} isLoading={false} />);

    expect(screen.getByText('CREATED')).toBeInTheDocument();
    expect(screen.getByText('STATUS_CHANGED')).toBeInTheDocument();
    expect(screen.getByText('Jane Customer')).toBeInTheDocument();
    expect(screen.getByText('(Actor #10)')).toBeInTheDocument();
    expect(screen.getByText('Agent Alex')).toBeInTheDocument();
    expect(screen.getByText('(Actor #22)')).toBeInTheDocument();
    expect(screen.getByText('IN_PROGRESS')).toBeInTheDocument();
    expect(screen.getByText('Date unavailable')).toBeInTheDocument();

    expect(container.querySelector('.dark\\:bg-slate-800\\/40')).toBeInTheDocument();
  });
});
