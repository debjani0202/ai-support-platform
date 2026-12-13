import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent } from '@testing-library/react';
import { CommentTimeline } from '@/components/tickets/CommentTimeline';
import * as useAuthHook from '@/hooks/useAuth';
import type { CommentResponse } from '@/types/comment.types';

vi.mock('@/hooks/useAuth');

describe('CommentTimeline', () => {
  const currentUser = {
    userId: 10,
    name: 'Jane Customer',
    email: 'jane@example.com',
    role: 'CUSTOMER' as const,
  };

  beforeEach(() => {
    vi.clearAllMocks();
    vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
      user: currentUser,
      token: 'jwt-token',
      isAuthenticated: true,
      isInitializing: false,
      login: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    cleanup();
  });

  it('renders loading skeleton when isLoading is true', () => {
    render(<CommentTimeline comments={[]} isLoading={true} />);
    expect(screen.getByLabelText('Loading comments')).toBeInTheDocument();
  });

  it('renders accessible error banner with Retry action instead of empty state when error is set', () => {
    const onRetry = vi.fn();
    render(
      <CommentTimeline
        comments={[]}
        isLoading={false}
        error="Failed to load discussion comments."
        onRetry={onRetry}
      />
    );

    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Failed to load discussion comments.');
    expect(screen.queryByText('No comments yet')).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }));
    expect(onRetry).toHaveBeenCalledTimes(1);
  });

  it('renders empty state when loaded with zero comments and no error', () => {
    render(<CommentTimeline comments={[]} isLoading={false} />);
    expect(screen.getByText('No comments yet')).toBeInTheDocument();
    expect(
      screen.getByText('Be the first to add a note or reply to this ticket below.')
    ).toBeInTheDocument();
  });

  it('renders comments with "You" badge for current user, multiline preservation, dark classes, and safe date fallback', () => {
    const comments: CommentResponse[] = [
      {
        id: 1,
        ticketId: 5,
        authorId: 10,
        authorName: 'Jane Customer',
        content: 'Line 1\nLine 2',
        createdAt: '2026-11-20T10:00:00Z',
      },
      {
        id: 2,
        ticketId: 5,
        authorId: 22,
        authorName: 'Agent Alex',
        content: 'Checking logs now.',
        createdAt: 'not-a-valid-date',
      },
    ];

    const { container } = render(<CommentTimeline comments={comments} isLoading={false} />);

    expect(screen.getByText('Jane Customer')).toBeInTheDocument();
    expect(screen.getByText('You')).toBeInTheDocument();
    expect(screen.getByText('(User #10)')).toBeInTheDocument();
    expect(screen.getByText('Agent Alex')).toBeInTheDocument();
    expect(screen.getByText('(User #22)')).toBeInTheDocument();
    expect(screen.getByText(/Line 1/)).toHaveClass('whitespace-pre-wrap');
    expect(screen.getByText('Date unavailable')).toBeInTheDocument();

    // Dark theme card classes present
    expect(container.querySelector('.dark\\:bg-indigo-950\\/30')).toBeInTheDocument();
    expect(container.querySelector('.dark\\:bg-slate-800\\/40')).toBeInTheDocument();
  });
});
