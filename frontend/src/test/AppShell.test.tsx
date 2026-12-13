import { describe, it, expect, vi, afterEach } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { AppShell } from '@/components/layout/AppShell';
import * as AuthHook from '@/hooks/useAuth';

vi.mock('@/hooks/useAuth', () => ({
  useAuth: vi.fn(),
}));

vi.mock('@/lib/api/notifications', () => ({
  getUnreadCountApi: vi.fn().mockResolvedValue({ unreadCount: 0 }),
  getMyNotificationsApi: vi.fn().mockResolvedValue({ content: [], totalElements: 0 }),
  markNotificationAsReadApi: vi.fn().mockResolvedValue({}),
  markAllNotificationsAsReadApi: vi.fn().mockResolvedValue({}),
}));

describe('AppShell Component', () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  const mockUser = {
    userId: 10,
    name: 'Sarah Connor',
    email: 'sarah@example.com',
    role: 'CUSTOMER' as const,
  };

  it('renders persistent AppNavbar, Outlet child content, and AppFooter', () => {
    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: mockUser,
      token: 'mock-token',
      isAuthenticated: true,
      login: vi.fn(),
      logout: vi.fn().mockResolvedValue(undefined),
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <Routes>
          <Route element={<AppShell />}>
            <Route path="/dashboard" element={<div data-testid="dashboard-content">Mock Dashboard View</div>} />
          </Route>
        </Routes>
      </MemoryRouter>
    );

    // Navbar checks
    expect(screen.getByLabelText('AI Support Platform Dashboard')).toBeDefined();
    expect(screen.getByLabelText('Main Navigation')).toBeDefined();

    // Outlet content check
    expect(screen.getByTestId('dashboard-content')).toBeDefined();
    expect(screen.getByText('Mock Dashboard View')).toBeDefined();

    // Footer checks
    expect(screen.getByLabelText('Footer Navigation')).toBeDefined();
    expect(screen.getByText('Smarter Support. Faster Resolutions.')).toBeDefined();

    // Both navbar and footer contain the brand title
    const brandTitles = screen.getAllByText('AI Support Platform');
    expect(brandTitles.length).toBeGreaterThanOrEqual(2);
  });
});
