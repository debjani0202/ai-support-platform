import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, cleanup, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider } from '@/context/AuthContext';
import { ProtectedRoute } from '@/routes/ProtectedRoute';
import { AppShell } from '@/components/layout/AppShell';
import { useAuth } from '@/hooks/useAuth';
import { SESSION_STORAGE_KEY } from '@/lib/api/client';
import * as authApi from '@/lib/api/auth';
import * as notificationsApi from '@/lib/api/notifications';

vi.mock('@/lib/api/notifications', () => ({
  getUnreadCountApi: vi.fn().mockResolvedValue({ unreadCount: 0 }),
  getMyNotificationsApi: vi.fn().mockResolvedValue({ content: [], totalElements: 0 }),
  markNotificationAsReadApi: vi.fn().mockResolvedValue({}),
  markAllNotificationsAsReadApi: vi.fn().mockResolvedValue({}),
}));

vi.mock('sonner', () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

function TestPublicLoginRoute() {
  const { isAuthenticated, isInitializing } = useAuth();
  if (isInitializing) return null;
  if (isAuthenticated) {
    return <Navigate to="/dashboard" replace />;
  }
  return <div data-testid="login-page">Login Screen</div>;
}

function makeUnexpiredJwt(): string {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = btoa(
    JSON.stringify({ sub: '10', exp: Math.floor(Date.now() / 1000) + 3600 })
  );
  return `${header}.${payload}.sig`;
}

describe('AppNavbar + AuthProvider + PublicRoute Sequential Logout Integration', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({
        userId: 10,
        name: 'Jane Customer',
        email: 'jane@example.com',
        role: 'CUSTOMER',
        accessToken: makeUnexpiredJwt(),
        tokenType: 'Bearer',
      })
    );
    void notificationsApi;
  });

  afterEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
    cleanup();
  });

  function renderAuthenticatedApp() {
    return render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<TestPublicLoginRoute />} />
            <Route element={<ProtectedRoute />}>
              <Route element={<AppShell />}>
                <Route
                  path="/dashboard"
                  element={<div data-testid="customer-dashboard">Customer Dashboard</div>}
                />
              </Route>
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    );
  }

  it('clears session and lands on /login without PublicRoute bounce on slow logout success', async () => {
    let resolveLogoutApi!: () => void;
    const logoutApiSpy = vi.spyOn(authApi, 'logoutApi').mockImplementation(
      () =>
        new Promise<void>((resolve) => {
          resolveLogoutApi = resolve;
        })
    );

    renderAuthenticatedApp();

    await waitFor(() => {
      expect(screen.getByTestId('customer-dashboard')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByLabelText('Toggle navigation menu'));
    const signOutBtn = screen.getByRole('button', { name: /Sign Out/i });
    fireEvent.click(signOutBtn);

    // While logout API is still running, navbar stays stable & button is disabled
    expect(logoutApiSpy).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('customer-dashboard')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Signing out/i })).toBeDisabled();

    // Complete backend logout call
    resolveLogoutApi();

    await waitFor(() => {
      expect(screen.getByTestId('login-page')).toBeInTheDocument();
    });
    expect(screen.queryByTestId('customer-dashboard')).not.toBeInTheDocument();
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });

  it('clears local auth state and lands on /login even when logoutApi fails', async () => {
    const consoleWarnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {});
    const logoutApiSpy = vi
      .spyOn(authApi, 'logoutApi')
      .mockRejectedValueOnce(new Error('503 Service Unavailable'));

    renderAuthenticatedApp();

    await waitFor(() => {
      expect(screen.getByTestId('customer-dashboard')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByLabelText('Toggle navigation menu'));
    fireEvent.click(screen.getByRole('button', { name: /Sign Out/i }));

    await waitFor(() => {
      expect(logoutApiSpy).toHaveBeenCalledTimes(1);
      expect(screen.getByTestId('login-page')).toBeInTheDocument();
    });

    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
    expect(screen.queryByTestId('customer-dashboard')).not.toBeInTheDocument();
    consoleWarnSpy.mockRestore();
  });
});
