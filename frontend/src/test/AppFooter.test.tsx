import { describe, it, expect, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { AppFooter } from '@/components/layout/AppFooter';
import * as AuthHook from '@/hooks/useAuth';

vi.mock('@/hooks/useAuth', () => ({
  useAuth: vi.fn(),
}));

describe('AppFooter Component', () => {
  it('renders text-only brand title and product description', () => {
    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: { userId: 1, name: 'Alice Customer', email: 'alice@example.com', role: 'CUSTOMER' },
      token: 'mock-token',
      isAuthenticated: true,
      login: vi.fn(),
      logout: vi.fn().mockResolvedValue(undefined),
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter>
        <AppFooter />
      </MemoryRouter>
    );

    expect(screen.getByText('AI Support Platform')).toBeDefined();
    expect(
      screen.getByText('Intelligent ticket classification and support workflow automation')
    ).toBeDefined();
    expect(screen.getByText('Smarter Support. Faster Resolutions.')).toBeDefined();
  });

  it('renders dynamic copyright year matching current year', () => {
    vi.mocked(AuthHook.useAuth).mockReturnValue({
      isInitializing: false,
      user: { userId: 1, name: 'Alice Customer', email: 'alice@example.com', role: 'CUSTOMER' },
      token: 'mock-token',
      isAuthenticated: true,
      login: vi.fn(),
      logout: vi.fn().mockResolvedValue(undefined),
      refreshSession: vi.fn().mockResolvedValue(undefined),
    });

    render(
      <MemoryRouter>
        <AppFooter />
      </MemoryRouter>
    );

    const currentYear = new Date().getFullYear().toString();
    expect(screen.getByText(new RegExp(`© ${currentYear} AI Support Platform`))).toBeDefined();
    expect(screen.getByText(/All rights reserved/i)).toBeDefined();
  });

  it('renders appropriate verified links for CUSTOMER role', () => {
    render(
      <MemoryRouter>
        <AppFooter user={{ role: 'CUSTOMER', name: 'John Doe', email: 'john@example.com' }} />
      </MemoryRouter>
    );

    const footerNav = screen.getByLabelText('Footer Navigation');
    expect(footerNav).toBeDefined();

    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'My Tickets' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Submit Ticket' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(screen.queryByRole('link', { name: 'Agent Requests' })).toBeNull();
  });

  it('renders appropriate verified links for AGENT role', () => {
    render(
      <MemoryRouter>
        <AppFooter user={{ role: 'AGENT', name: 'Agent Smith', email: 'agent@example.com' }} />
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Assigned Tickets' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Submit Ticket' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(screen.queryByRole('link', { name: 'My Tickets' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'Agent Requests' })).toBeNull();
    expect(screen.queryByText(/unassigned/i)).toBeNull();
  });

  it('renders appropriate verified links for ADMIN role and suppresses Submit Ticket', () => {
    render(
      <MemoryRouter>
        <AppFooter user={{ role: 'ADMIN', name: 'Super Admin', email: 'admin@example.com' }} />
      </MemoryRouter>
    );

    expect(screen.getByRole('link', { name: 'Dashboard' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'All Tickets' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Agent Requests' })).toBeDefined();
    expect(screen.getByRole('link', { name: 'Notifications' })).toBeDefined();
    expect(screen.queryByRole('link', { name: 'Submit Ticket' })).toBeNull();
    expect(screen.queryByRole('link', { name: 'My Tickets' })).toBeNull();
  });
});
