import { describe, expect, it, afterEach, vi, beforeEach } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage';
import * as authApi from '@/lib/api/auth';
import { toast } from 'sonner';

vi.mock('@/lib/api/auth');
vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

describe('ForgotPasswordPage - Local Dev Password Reset Link', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  const renderComponent = () => {
    return render(
      <MemoryRouter>
        <ForgotPasswordPage />
      </MemoryRouter>
    );
  };

  it('renders forgot password form initially', () => {
    renderComponent();

    expect(screen.getByRole('heading', { name: /Forgot your password\?/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/Email address/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Send Reset Link/i })).toBeInTheDocument();
    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
  });

  it('displays development panel and link when devResetLink is returned by API', async () => {
    const mockDevLink = 'http://localhost:5173/reset-password?token=a1b2c3d4e5f6';
    vi.mocked(authApi.forgotPasswordApi).mockResolvedValueOnce({
      message: 'If an account exists with this email address, a password reset link has been sent.',
      devResetLink: mockDevLink,
    });

    renderComponent();

    fireEvent.change(screen.getByLabelText(/Email address/i), {
      target: { value: 'user@example.com' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Check your inbox')).toBeInTheDocument();
    });

    expect(
      screen.getByText('If an account exists with this email address, a password reset link has been sent.')
    ).toBeInTheDocument();

    const devPanel = screen.getByTestId('dev-reset-panel');
    expect(devPanel).toBeInTheDocument();
    expect(screen.getByText('[Local Dev] Simulated Email Dispatch')).toBeInTheDocument();
    expect(
      screen.getByText('Since no SMTP server is configured, use the simulated link below:')
    ).toBeInTheDocument();

    const devLink = screen.getByTestId('dev-reset-link');
    expect(devLink).toBeInTheDocument();
    expect(devLink).toHaveAttribute('href', mockDevLink);
    expect(devLink.textContent).toContain('Complete Password Reset');
    expect(toast.success).toHaveBeenCalledWith('Password reset instructions sent');
  });

  it('hides development panel when devResetLink is not returned in response', async () => {
    vi.mocked(authApi.forgotPasswordApi).mockResolvedValueOnce({
      message: 'If an account exists with this email address, a password reset link has been sent.',
    });

    renderComponent();

    fireEvent.change(screen.getByLabelText(/Email address/i), {
      target: { value: 'user@example.com' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Check your inbox')).toBeInTheDocument();
    });

    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
    expect(screen.queryByText('[Local Dev] Simulated Email Dispatch')).not.toBeInTheDocument();
  });

  it('hides development panel when devResetLink is empty string', async () => {
    vi.mocked(authApi.forgotPasswordApi).mockResolvedValueOnce({
      message: 'If an account exists with this email address, a password reset link has been sent.',
      devResetLink: '   ',
    });

    renderComponent();

    fireEvent.change(screen.getByLabelText(/Email address/i), {
      target: { value: 'user@example.com' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Check your inbox')).toBeInTheDocument();
    });

    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
  });

  it('displays validation error when submitting with empty email', async () => {
    renderComponent();

    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Email is required')).toBeInTheDocument();
    });

    expect(authApi.forgotPasswordApi).not.toHaveBeenCalled();
    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
  });

  it('displays validation error when submitting with invalid email format', async () => {
    renderComponent();

    fireEvent.change(screen.getByLabelText(/Email address/i), {
      target: { value: 'invalid-email' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Email must be valid')).toBeInTheDocument();
    });

    expect(authApi.forgotPasswordApi).not.toHaveBeenCalled();
    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
  });

  it('displays API error message when request fails', async () => {
    vi.mocked(authApi.forgotPasswordApi).mockRejectedValueOnce({
      status: 400,
      message: 'Too many requests. Please wait a moment.',
    });

    renderComponent();

    fireEvent.change(screen.getByLabelText(/Email address/i), {
      target: { value: 'user@example.com' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Send Reset Link/i }));

    await waitFor(() => {
      expect(screen.getByText('Too many requests. Please wait a moment.')).toBeInTheDocument();
    });

    expect(screen.queryByText('Check your inbox')).not.toBeInTheDocument();
    expect(screen.queryByTestId('dev-reset-panel')).not.toBeInTheDocument();
  });
});
