import { describe, expect, it, afterEach, beforeEach, vi } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { CommentForm } from '@/components/tickets/CommentForm';
import * as commentsApi from '@/lib/api/comments';
import { toast } from 'sonner';
import type { CommentResponse } from '@/types/comment.types';

vi.mock('@/lib/api/comments');
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

describe('CommentForm', () => {
  const mockTicketId = 6;
  const mockOnCommentAdded = vi.fn();

  const mockCommentResponse: CommentResponse = {
    id: 101,
    ticketId: mockTicketId,
    authorId: 2,
    authorName: 'Agent Support',
    content: 'We are investigating the reported issue.',
    createdAt: '2026-11-20T11:00:00Z',
  };

  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it('renders initial empty state with disabled submit button, placeholder, and character counter', () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    expect(textarea).toBeInTheDocument();
    expect(textarea).toHaveValue('');

    expect(screen.getByText('0 / 5000 chars')).toBeInTheDocument();

    const submitButton = screen.getByRole('button', { name: /post reply/i });
    expect(submitButton).toBeInTheDocument();
    expect(submitButton).toBeDisabled();
  });

  it('updates character counter and enables submit button when user types valid content', () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: 'Hello support team' } });

    expect(textarea).toHaveValue('Hello support team');
    expect(screen.getByText('18 / 5000 chars')).toBeInTheDocument();
    expect(submitButton).toBeEnabled();
  });

  it('submits valid comment, calls API with trimmed content, resets input, shows toast, and calls callback', async () => {
    vi.spyOn(commentsApi, 'createTicketCommentApi').mockResolvedValue(mockCommentResponse);

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: '  We are investigating the reported issue.  ' } });
    expect(submitButton).toBeEnabled();

    fireEvent.click(submitButton);

    await waitFor(() => {
      expect(commentsApi.createTicketCommentApi).toHaveBeenCalledTimes(1);
      expect(commentsApi.createTicketCommentApi).toHaveBeenCalledWith(mockTicketId, {
        content: 'We are investigating the reported issue.',
      });
      expect(toast.success).toHaveBeenCalledWith('Comment added to conversation.');
      expect(mockOnCommentAdded).toHaveBeenCalledWith(mockCommentResponse);
      expect(textarea).toHaveValue('');
      expect(screen.getByText('0 / 5000 chars')).toBeInTheDocument();
    });
  });

  it('displays error "Comment cannot be empty." when form submission is triggered with whitespace only', async () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    fireEvent.change(textarea, { target: { value: '   ' } });

    // Submit via form element
    const form = textarea.closest('form')!;
    fireEvent.submit(form);

    await waitFor(() => {
      expect(screen.getByText('Comment cannot be empty.')).toBeInTheDocument();
      expect(commentsApi.createTicketCommentApi).not.toHaveBeenCalled();
      expect(mockOnCommentAdded).not.toHaveBeenCalled();
    });
  });

  it('displays error "Comment cannot exceed 5000 characters." when content length exceeds limit', async () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const overlyLongText = 'a'.repeat(5001);

    fireEvent.change(textarea, { target: { value: overlyLongText } });
    const form = textarea.closest('form')!;
    fireEvent.submit(form);

    await waitFor(() => {
      expect(screen.getByText('Comment cannot exceed 5000 characters.')).toBeInTheDocument();
      expect(commentsApi.createTicketCommentApi).not.toHaveBeenCalled();
    });
  });

  it('clears validation error message as soon as user types into the textarea', async () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    fireEvent.change(textarea, { target: { value: '   ' } });

    const form = textarea.closest('form')!;
    fireEvent.submit(form);

    expect(await screen.findByText('Comment cannot be empty.')).toBeInTheDocument();

    // Type new character
    fireEvent.change(textarea, { target: { value: 'A' } });

    expect(screen.queryByText('Comment cannot be empty.')).not.toBeInTheDocument();
  });

  it('disables textarea and submit button while submission is in-flight', async () => {
    let resolvePromise: (val: CommentResponse) => void = () => {};
    const pendingPromise = new Promise<CommentResponse>((resolve) => {
      resolvePromise = resolve;
    });
    vi.spyOn(commentsApi, 'createTicketCommentApi').mockReturnValue(pendingPromise);

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: 'Valid comment' } });
    fireEvent.click(submitButton);

    expect(textarea).toBeDisabled();
    expect(submitButton).toBeDisabled();

    // Resolve in-flight request
    resolvePromise(mockCommentResponse);

    await waitFor(() => {
      expect(textarea).not.toBeDisabled();
      expect(mockOnCommentAdded).toHaveBeenCalled();
    });
  });

  it('displays field validation error when API rejects with errors.content', async () => {
    vi.spyOn(commentsApi, 'createTicketCommentApi').mockRejectedValue({
      errors: {
        content: 'Content contains forbidden syntax or tags.',
      },
    });

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: 'Suspicious payload' } });
    fireEvent.click(submitButton);

    await waitFor(() => {
      expect(screen.getByText('Content contains forbidden syntax or tags.')).toBeInTheDocument();
      expect(mockOnCommentAdded).not.toHaveBeenCalled();
    });
  });

  it('displays top-level error message when API rejects with message string', async () => {
    vi.spyOn(commentsApi, 'createTicketCommentApi').mockRejectedValue({
      message: 'Ticket is locked and cannot receive comments.',
    });

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: 'New note' } });
    fireEvent.click(submitButton);

    await waitFor(() => {
      expect(screen.getByText('Ticket is locked and cannot receive comments.')).toBeInTheDocument();
      expect(mockOnCommentAdded).not.toHaveBeenCalled();
    });
  });

  it('displays generic fallback error message when API rejects with unexpected error', async () => {
    vi.spyOn(commentsApi, 'createTicketCommentApi').mockRejectedValue(new Error());

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByPlaceholderText(/type your message or update here/i);
    const submitButton = screen.getByRole('button', { name: /post reply/i });

    fireEvent.change(textarea, { target: { value: 'New note' } });
    fireEvent.click(submitButton);

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('Failed to post comment. Please try again.');
      expect(mockOnCommentAdded).not.toHaveBeenCalled();
    });
  });

  it('associates the Add Reply label with the textarea and shows plain-text preservation helper copy', () => {
    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByLabelText(/Add Reply \/ Note/i);
    expect(textarea).toHaveAttribute('id', 'comment-content-input');
    expect(
      screen.getByText('Plain text — line breaks and spacing are preserved')
    ).toBeInTheDocument();
    expect(textarea).toHaveClass('dark:text-slate-100');
  });

  it('prevents duplicate submissions while a request is already in flight', async () => {
    let resolveRequest!: (value: CommentResponse) => void;
    const pendingPromise = new Promise<CommentResponse>((resolve) => {
      resolveRequest = resolve;
    });
    const createSpy = vi
      .spyOn(commentsApi, 'createTicketCommentApi')
      .mockReturnValue(pendingPromise);

    render(<CommentForm ticketId={mockTicketId} onCommentAdded={mockOnCommentAdded} />);

    const textarea = screen.getByLabelText(/Add Reply \/ Note/i);
    fireEvent.change(textarea, { target: { value: 'Checking twice' } });

    const form = textarea.closest('form')!;
    fireEvent.submit(form);
    fireEvent.submit(form);

    expect(createSpy).toHaveBeenCalledTimes(1);

    resolveRequest(mockCommentResponse);
    await waitFor(() => {
      expect(mockOnCommentAdded).toHaveBeenCalledTimes(1);
    });
  });
});
