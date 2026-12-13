import { describe, expect, it, afterEach, vi } from 'vitest';
import { render, screen, cleanup } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { DashboardPlaceholder } from '@/pages/dashboard/DashboardPlaceholder';
import * as useAuthHook from '@/hooks/useAuth';
import * as notificationsApi from '@/lib/api/notifications';
import * as ticketsApi from '@/lib/api/tickets';

vi.mock('@/hooks/useAuth');
vi.mock('@/lib/api/notifications');
vi.mock('@/lib/api/tickets');

describe('DashboardPlaceholder', () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  it('renders CustomerDashboardView with user details without redundantly fetching unread notifications', () => {
    vi.mocked(useAuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      isAuthenticated: true,
      user: {
        userId: 7,
        name: 'Customer Alice',
        email: 'alice@example.com',
        role: 'CUSTOMER',
      },
      token: 'mock-token',
      login: vi.fn(),
      logout: vi.fn().mockResolvedValue(undefined),
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    vi.mocked(ticketsApi.getTicketStatsApi).mockResolvedValue({
      total: 2,
      open: 1,
      inProgress: 1,
      resolved: 0,
    });
    vi.mocked(ticketsApi.getTicketsApi).mockResolvedValue({
      content: [],
      page: 0,
      size: 5,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });

    render(
      <MemoryRouter>
        <DashboardPlaceholder />
      </MemoryRouter>
    );

    expect(screen.getByText(/Welcome back,/i)).toBeDefined();
    expect(screen.getByText(/Customer Alice!/i)).toBeDefined();
    expect(notificationsApi.getUnreadCountApi).not.toHaveBeenCalled();
  });
});
