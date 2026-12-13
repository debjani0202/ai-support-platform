import { describe, it, expect, vi, afterEach } from 'vitest';
import { render, screen, cleanup, fireEvent, within, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route } from 'react-router-dom';
import { AppNavbar } from '@/components/layout/AppNavbar';
import * as AuthHook from '@/hooks/useAuth';
import { toast } from 'sonner';

vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

vi.mock('@/hooks/useAuth', () => ({
  useAuth: vi.fn(),
}));

vi.mock('@/lib/api/notifications', () => ({
  getUnreadCountApi: vi.fn().mockResolvedValue({ unreadCount: 3 }),
  getMyNotificationsApi: vi.fn().mockResolvedValue({ content: [], totalElements: 0 }),
  markNotificationAsReadApi: vi.fn().mockResolvedValue({}),
  markAllNotificationsAsReadApi: vi.fn().mockResolvedValue({}),
}));

describe('AppNavbar Component', () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  const mockCustomer = {
    userId: 1,
    name: 'Alice Customer',
    email: 'alice@example.com',
    role: 'CUSTOMER' as const,
  };

  const mockAgent = {
    userId: 2,
    name: 'Bob Agent',
    email: 'bob@example.com',
    role: 'AGENT' as const,
  };

  const mockAdmin = {
    userId: 3,
    name: 'Charlie Admin',
    email: 'admin@example.com',
    role: 'ADMIN' as const,
  };

  it('renders text-only brand title and links to dashboard', () => {
    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: mockCustomer,
      token: 'tok',
      isAuthenticated: true,
      login: vi.fn(),
      logout: vi.fn().mockResolvedValue(undefined),
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter>
        <AppNavbar />
      </MemoryRouter>
    );

    const brandLink = screen.getByLabelText('AI Support Platform Dashboard');
    expect(brandLink).toBeDefined();
    expect(screen.getByText('AI Support Platform')).toBeDefined();
  });

  it('renders role-appropriate navigation items for CUSTOMER', () => {
    render(
      <MemoryRouter>
        <AppNavbar user={mockCustomer} />
      </MemoryRouter>
    );

    const mainNav = screen.getByLabelText('Main Navigation');
    expect(mainNav).toBeDefined();

    expect(within(mainNav).getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'My Tickets' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Submit Ticket' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(within(mainNav).queryByRole('link', { name: 'Agent Requests' })).toBeNull();
  });

  it('renders role-appropriate navigation items for AGENT', () => {
    render(
      <MemoryRouter>
        <AppNavbar user={mockAgent} />
      </MemoryRouter>
    );

    const mainNav = screen.getByLabelText('Main Navigation');
    expect(within(mainNav).getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Assigned Tickets' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Submit Ticket' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(within(mainNav).queryByRole('link', { name: 'My Tickets' })).toBeNull();
    expect(within(mainNav).queryByRole('link', { name: 'Agent Requests' })).toBeNull();
    expect(screen.queryByText(/unassigned/i)).toBeNull();
  });

  it('renders role-appropriate navigation items for ADMIN and hides Submit Ticket', () => {
    render(
      <MemoryRouter>
        <AppNavbar user={mockAdmin} />
      </MemoryRouter>
    );

    const mainNav = screen.getByLabelText('Main Navigation');
    expect(within(mainNav).getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'All Tickets' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Agent Requests' })).toBeDefined();
    expect(within(mainNav).getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(within(mainNav).queryByRole('link', { name: 'Submit Ticket' })).toBeNull();
    expect(within(mainNav).queryByRole('link', { name: 'My Tickets' })).toBeNull();
  });

  it('toggles mobile drawer navigation on hamburger button click and closes on Escape', () => {
    render(
      <MemoryRouter>
        <AppNavbar user={mockCustomer} />
      </MemoryRouter>
    );

    const toggleButton = screen.getByLabelText('Toggle navigation menu');
    expect(toggleButton.getAttribute('aria-expanded')).toBe('false');

    // Click to open mobile navigation drawer
    fireEvent.click(toggleButton);
    expect(toggleButton.getAttribute('aria-expanded')).toBe('true');

    const mobileNav = screen.getByLabelText('Mobile Navigation');
    expect(mobileNav).toBeDefined();
    expect(screen.getByText('alice@example.com')).toBeDefined();
    expect(screen.getByRole('button', { name: /Sign Out/i })).toBeDefined();

    // Press Escape to close
    fireEvent.keyDown(window, { key: 'Escape' });
    expect(toggleButton.getAttribute('aria-expanded')).toBe('false');
  });

  it('renders user profile menu trigger and identity badge', () => {
    render(
      <MemoryRouter>
        <AppNavbar user={mockAdmin} />
      </MemoryRouter>
    );

    const userMenuButton = screen.getByLabelText('Open user menu');
    expect(userMenuButton).toBeDefined();
    expect(screen.getByText('Charlie Admin')).toBeDefined();
    expect(screen.getByText('ADMIN')).toBeDefined();
  });

  it('awaits logout completion before navigating to /login and prevents duplicate submissions', async () => {
    let resolveLogout!: () => void;
    const logoutSpy = vi.fn(
      () =>
        new Promise<void>((resolve) => {
          resolveLogout = resolve;
        })
    );

    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: mockCustomer,
      token: 'tok',
      isAuthenticated: true,
      login: vi.fn(),
      logout: logoutSpy,
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Routes>
          <Route path="/dashboard" element={<AppNavbar />} />
          <Route path="/login" element={<div data-testid="login-route">Login Page</div>} />
        </Routes>
      </MemoryRouter>
    );

    // Open mobile drawer to inspect Sign Out button directly
    fireEvent.click(screen.getByLabelText('Toggle navigation menu'));
    const signOutBtn = screen.getByRole('button', { name: /Sign Out/i });

    // Click twice rapidly while logout promise is still pending
    fireEvent.click(signOutBtn);
    fireEvent.click(signOutBtn);

    expect(logoutSpy).toHaveBeenCalledTimes(1);
    expect(screen.getByRole('button', { name: /Signing out/i })).toBeDisabled();
    // Must NOT navigate before logout settles
    expect(screen.queryByTestId('login-route')).toBeNull();

    resolveLogout();

    await waitFor(() => {
      expect(screen.getByTestId('login-route')).toBeInTheDocument();
      expect(toast.info).toHaveBeenCalledWith('You have been logged out.');
    });
  });

  it('still navigates to /login safely if auth.logout rejects', async () => {
    const logoutSpy = vi.fn().mockRejectedValue(new Error('Network offline'));

    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: mockCustomer,
      token: 'tok',
      isAuthenticated: true,
      login: vi.fn(),
      logout: logoutSpy,
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Routes>
          <Route path="/dashboard" element={<AppNavbar />} />
          <Route path="/login" element={<div data-testid="login-route">Login Page</div>} />
        </Routes>
      </MemoryRouter>
    );

    fireEvent.click(screen.getByLabelText('Toggle navigation menu'));
    fireEvent.click(screen.getByRole('button', { name: /Sign Out/i }));

    await waitFor(() => {
      expect(logoutSpy).toHaveBeenCalledTimes(1);
      expect(screen.getByTestId('login-route')).toBeInTheDocument();
    });
  });
});
