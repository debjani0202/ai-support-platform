import { describe, expect, it, beforeEach, afterEach, vi } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppRoutes } from '@/routes/AppRoutes';
import * as useAuthHook from '@/hooks/useAuth';
import type { AuthContextType } from '@/context/AuthContext';

// Mock page components to isolate router logic and avoid triggering external API calls
vi.mock('@/pages/public/LandingPage', () => ({
  LandingPage: () => <div data-testid="landing-page">Landing Page Mock</div>,
}));

vi.mock('@/pages/auth/LoginPage', () => ({
  LoginPage: () => <div data-testid="login-page">Login Page Mock</div>,
}));

vi.mock('@/pages/auth/RegisterPage', () => ({
  RegisterPage: () => <div data-testid="register-page">Register Page Mock</div>,
}));

vi.mock('@/pages/auth/ForgotPasswordPage', () => ({
  ForgotPasswordPage: () => <div data-testid="forgot-password-page">Forgot Password Mock</div>,
}));

vi.mock('@/pages/auth/ResetPasswordPage', () => ({
  ResetPasswordPage: () => <div data-testid="reset-password-page">Reset Password Mock</div>,
}));

vi.mock('@/pages/dashboard/DashboardPlaceholder', () => ({
  DashboardPlaceholder: () => <div data-testid="dashboard-page">Dashboard Mock</div>,
}));

vi.mock('@/pages/tickets/TicketListPage', () => ({
  TicketListPage: () => <div data-testid="ticket-list-page">Ticket List Mock</div>,
}));

vi.mock('@/pages/tickets/CreateTicketPage', () => ({
  CreateTicketPage: () => <div data-testid="create-ticket-page">Create Ticket Mock</div>,
}));

vi.mock('@/pages/tickets/TicketDetailPage', () => ({
  TicketDetailPage: () => <div data-testid="ticket-detail-page">Ticket Detail Mock</div>,
}));

vi.mock('@/pages/admin/AgentRequestsPage', () => ({
  AgentRequestsPage: () => <div data-testid="agent-requests-page">Agent Requests Mock</div>,
}));

vi.mock('@/pages/error/ForbiddenPage', () => ({
  ForbiddenPage: () => <div data-testid="forbidden-page">Forbidden Mock</div>,
}));

vi.mock('@/pages/error/NotFoundPage', () => ({
  NotFoundPage: () => <div data-testid="not-found-page">Not Found Mock</div>,
}));

vi.mock('@/hooks/useAuth');

function mockAuth(overrides: Partial<AuthContextType> = {}) {
  vi.spyOn(useAuthHook, 'useAuth').mockReturnValue({
    isInitializing: false,
    isAuthenticated: false,
    user: null,
    token: null,
    login: vi.fn(),
    logout: vi.fn(),
    refreshSession: vi.fn(),
    ...overrides,
  });
}

describe('AppRoutes Top-Level Integration', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  afterEach(() => {
    cleanup();
  });

  it('renders LandingPage on public root route "/"', async () => {
    mockAuth({ isAuthenticated: false });

    render(
      <MemoryRouter initialEntries={['/']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('landing-page')).toBeInTheDocument();
  });

  it('renders TicketDetailPage on nested route "/tickets/6" when authenticated', async () => {
    mockAuth({
      isAuthenticated: true,
      user: {
        userId: 5,
        name: 'Test Customer',
        email: 'customer@example.com',
        role: 'CUSTOMER',
      },
    });

    render(
      <MemoryRouter initialEntries={['/tickets/6']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('ticket-detail-page')).toBeInTheDocument();
  });

  it('redirects unauthenticated guest accessing protected route "/tickets/6" to "/login"', async () => {
    mockAuth({ isAuthenticated: false });

    render(
      <MemoryRouter initialEntries={['/tickets/6']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('login-page')).toBeInTheDocument();
  });

  it('redirects authenticated user accessing public guest route "/login" to "/dashboard"', async () => {
    mockAuth({
      isAuthenticated: true,
      user: {
        userId: 5,
        name: 'Test Customer',
        email: 'customer@example.com',
        role: 'CUSTOMER',
      },
    });

    render(
      <MemoryRouter initialEntries={['/login']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('dashboard-page')).toBeInTheDocument();
  });

  it('renders ForbiddenPage on direct navigation to "/403"', async () => {
    mockAuth({ isAuthenticated: false });

    render(
      <MemoryRouter initialEntries={['/403']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('forbidden-page')).toBeInTheDocument();
  });

  it('renders NotFoundPage on any invalid route "*"', async () => {
    mockAuth({ isAuthenticated: false });

    render(
      <MemoryRouter initialEntries={['/nonexistent-route-for-testing']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('not-found-page')).toBeInTheDocument();
  });

  it('redirects non-admin user accessing "/admin/agent-requests" to "/403"', async () => {
    mockAuth({
      isAuthenticated: true,
      user: {
        userId: 5,
        name: 'Customer User',
        email: 'customer@example.com',
        role: 'CUSTOMER',
      },
    });

    render(
      <MemoryRouter initialEntries={['/admin/agent-requests']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('forbidden-page')).toBeInTheDocument();
  });

  it('renders AgentRequestsPage for ADMIN role accessing "/admin/agent-requests"', async () => {
    mockAuth({
      isAuthenticated: true,
      user: {
        userId: 6,
        name: 'Admin User',
        email: 'admin@example.com',
        role: 'ADMIN',
      },
    });

    render(
      <MemoryRouter initialEntries={['/admin/agent-requests']}>
        <AppRoutes />
      </MemoryRouter>
    );

    expect(await screen.findByTestId('agent-requests-page')).toBeInTheDocument();
  });
});
