import { useState, useEffect, useRef } from 'react';
import { Link, NavLink, useNavigate } from 'react-router-dom';
import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import { useAuth } from '@/hooks/useAuth';
import {
  PlusCircle,
  LayoutDashboard,
  Ticket as TicketIcon,
  LogOut,
  Bell,
  KeyRound,
  ChevronDown,
  User,
  UserCheck,
  Menu,
  X,
} from 'lucide-react';
import { ThemeToggle } from '@/components/common/ThemeToggle';
import { NotificationBell } from '@/components/notifications/NotificationBell';
import { toast } from 'sonner';

interface AppNavbarUser {
  userId?: number;
  name?: string;
  email?: string;
  role?: string;
}

interface AppNavbarProps {
  user?: AppNavbarUser | null;
}

export function AppNavbar({ user: propUser }: AppNavbarProps = {}) {
  const auth = useAuth();
  const user = propUser !== undefined ? propUser : auth?.user;
  const navigate = useNavigate();
  const [mobileNavOpen, setMobileNavOpen] = useState(false);
  const [isLoggingOut, setIsLoggingOut] = useState(false);
  const isLoggingOutRef = useRef(false);
  const isMountedRef = useRef(true);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setMobileNavOpen(false);
      }
    };
    if (mobileNavOpen) {
      window.addEventListener('keydown', handleKeyDown);
    }
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
    };
  }, [mobileNavOpen]);

  const handleLogout = async () => {
    if (isLoggingOutRef.current) {
      return;
    }

    isLoggingOutRef.current = true;
    setIsLoggingOut(true);

    try {
      await auth?.logout?.();
    } catch {
      // Defensive catch: AuthContext.logout handles API failures internally,
      // but mocked or custom callers might reject; proceed with local exit.
    } finally {
      if (isMountedRef.current) {
        setMobileNavOpen(false);
        isLoggingOutRef.current = false;
        setIsLoggingOut(false);
      }
      toast.info('You have been logged out.');
      navigate('/login');
    }
  };

  const navLinkClass = ({ isActive }: { isActive: boolean }) =>
    `inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium rounded-lg transition-colors ${
      isActive
        ? 'bg-indigo-50 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 font-semibold'
        : 'text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800'
    }`;

  const mobileNavLinkClass = ({ isActive }: { isActive: boolean }) =>
    `flex items-center gap-2 px-3 py-2 rounded-lg text-xs font-medium transition-colors ${
      isActive
        ? 'bg-indigo-50 dark:bg-indigo-950/60 text-indigo-700 dark:text-indigo-300 font-semibold'
        : 'text-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-slate-100'
    }`;

  const getRoleBadgeStyle = (role?: string) => {
    switch (role) {
      case 'ADMIN':
        return 'bg-purple-50 dark:bg-purple-950/50 text-purple-700 dark:text-purple-300 border-purple-200/80 dark:border-purple-800/60';
      case 'AGENT':
        return 'bg-blue-50 dark:bg-blue-950/50 text-blue-700 dark:text-blue-300 border-blue-200/80 dark:border-blue-800/60';
      default:
        return 'bg-emerald-50 dark:bg-emerald-950/50 text-emerald-700 dark:text-emerald-300 border-emerald-300 dark:border-emerald-800/60';
    }
  };

  const ticketsLabel =
    user?.role === 'AGENT'
      ? 'Assigned Tickets'
      : user?.role === 'ADMIN'
      ? 'All Tickets'
      : 'My Tickets';

  const displayName = user?.name?.trim() || 'User';
  const userInitial = displayName.charAt(0).toUpperCase();

  return (
    <header className="sticky top-0 z-40 w-full border-b border-slate-100 dark:border-slate-800 bg-white/95 dark:bg-slate-900/95 backdrop-blur-xs transition-colors">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-14 flex items-center justify-between">
        {/* Brand & Left Navigation */}
        <div className="flex items-center gap-6">
          <NavLink
            to="/dashboard"
            className="flex items-center rounded-lg p-1 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
            aria-label="AI Support Platform Dashboard"
          >
            <span className="font-bold text-slate-900 dark:text-white tracking-tight text-sm">
              AI Support Platform
            </span>
          </NavLink>

          <nav aria-label="Main Navigation" className="hidden md:flex items-center gap-1">
            <NavLink to="/dashboard" className={navLinkClass}>
              <LayoutDashboard className="w-4 h-4" />
              <span>Dashboard</span>
            </NavLink>
            <NavLink to="/tickets" end className={navLinkClass}>
              <TicketIcon className="w-4 h-4" />
              <span>{ticketsLabel}</span>
            </NavLink>
            {user?.role !== 'ADMIN' && (
              <NavLink to="/tickets/new" className={navLinkClass}>
                <PlusCircle className="w-4 h-4 text-indigo-600" />
                <span>Submit Ticket</span>
              </NavLink>
            )}
            <NavLink to="/notifications" className={navLinkClass}>
              <Bell className="w-4 h-4" />
              <span>Notifications</span>
            </NavLink>
            {user?.role === 'ADMIN' && (
              <NavLink to="/admin/agent-requests" className={navLinkClass}>
                <UserCheck className="w-4 h-4 text-indigo-600" />
                <span>Agent Requests</span>
              </NavLink>
            )}
          </nav>
        </div>

        {/* User Identity, Notification Bell & Profile Dropdown */}
        <div className="flex items-center gap-2 sm:gap-3">
          <ThemeToggle />
          <NotificationBell />

          <DropdownMenu.Root>
            <DropdownMenu.Trigger asChild>
              <button
                type="button"
                aria-label="Open user menu"
                className="flex items-center gap-2 p-1 rounded-full hover:bg-slate-100 dark:hover:bg-slate-800 text-slate-700 dark:text-slate-200 transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
              >
                <div className="w-8 h-8 rounded-full bg-purple-600 text-white font-bold text-xs flex items-center justify-center shadow-xs">
                  {userInitial}
                </div>
                <div className="hidden sm:flex flex-col items-start text-left">
                  <span className="text-xs font-semibold text-slate-800 dark:text-slate-200 max-w-[130px] truncate leading-tight">
                    {displayName}
                  </span>
                  <span
                    className={`inline-flex items-center gap-1 mt-0.5 px-1.5 py-0.2 rounded-full text-[9px] font-semibold border ${getRoleBadgeStyle(
                      user?.role
                    )}`}
                  >
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                    {user?.role || 'CUSTOMER'}
                  </span>
                </div>
                <ChevronDown className="hidden sm:inline w-3.5 h-3.5 text-slate-500 ml-0.5" />
              </button>
            </DropdownMenu.Trigger>

            <DropdownMenu.Portal>
              <DropdownMenu.Content
                align="end"
                sideOffset={8}
                className="w-56 rounded-xl bg-white dark:bg-slate-900 p-1.5 shadow-xl border border-slate-200 dark:border-slate-800 z-50 animate-in fade-in zoom-in-95 duration-150 focus:outline-none"
              >
                <div className="px-3 py-2 border-b border-slate-100 dark:border-slate-800">
                  <p className="text-xs font-bold text-slate-900 dark:text-slate-100 truncate">
                    {displayName}
                  </p>
                  <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                    {user?.email || 'User Account'}
                  </p>
                  <span
                    className={`mt-1.5 inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-semibold border ${getRoleBadgeStyle(
                      user?.role
                    )}`}
                  >
                    <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                    {user?.role || 'CUSTOMER'}
                  </span>
                </div>

                <DropdownMenu.Item asChild>
                  <Link
                    to="/profile"
                    className="flex items-center gap-2 px-3 py-2 text-xs font-medium text-slate-700 dark:text-slate-300 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-slate-100 cursor-pointer outline-none transition-colors"
                  >
                    <User className="w-3.5 h-3.5 text-slate-400" />
                    <span>Profile</span>
                  </Link>
                </DropdownMenu.Item>

                <DropdownMenu.Item asChild>
                  <Link
                    to="/change-password"
                    className="flex items-center gap-2 px-3 py-2 text-xs font-medium text-slate-700 dark:text-slate-300 rounded-lg hover:bg-slate-100 dark:hover:bg-slate-800 hover:text-slate-900 dark:hover:text-slate-100 cursor-pointer outline-none transition-colors"
                  >
                    <KeyRound className="w-3.5 h-3.5 text-slate-400" />
                    <span>Change Password</span>
                  </Link>
                </DropdownMenu.Item>

                <DropdownMenu.Separator className="h-px bg-slate-100 dark:border-slate-800 my-1" />

                <DropdownMenu.Item asChild>
                  <button
                    type="button"
                    disabled={isLoggingOut}
                    onClick={() => void handleLogout()}
                    className="w-full flex items-center gap-2 px-3 py-2 text-xs font-medium text-rose-600 dark:text-rose-400 rounded-lg hover:bg-rose-50 dark:hover:bg-rose-950/40 cursor-pointer outline-none transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
                  >
                    <LogOut className="w-3.5 h-3.5 text-rose-500" aria-hidden="true" />
                    <span>{isLoggingOut ? 'Signing out...' : 'Sign Out'}</span>
                  </button>
                </DropdownMenu.Item>
              </DropdownMenu.Content>
            </DropdownMenu.Portal>
          </DropdownMenu.Root>

          {/* Mobile Hamburger Button */}
          <button
            type="button"
            onClick={() => setMobileNavOpen((prev) => !prev)}
            aria-label="Toggle navigation menu"
            aria-expanded={mobileNavOpen}
            aria-controls="mobile-nav-panel"
            className="md:hidden p-2 rounded-lg text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer transition-colors"
          >
            {mobileNavOpen ? (
              <X className="w-5 h-5" />
            ) : (
              <Menu className="w-5 h-5" />
            )}
          </button>
        </div>
      </div>

      {/* Mobile Navigation Drawer */}
      {mobileNavOpen && (
        <div
          id="mobile-nav-panel"
          className="md:hidden border-t border-slate-100 dark:border-slate-800 bg-white/98 dark:bg-slate-900/98 px-4 pt-3 pb-5 shadow-lg space-y-3 animate-in slide-in-from-top-2 duration-150"
        >
          <div className="flex items-center gap-3 pb-3 border-b border-slate-100 dark:border-slate-800">
            <div className="w-9 h-9 rounded-full bg-purple-600 text-white font-bold text-sm flex items-center justify-center shadow-xs">
              {userInitial}
            </div>
            <div className="min-w-0">
              <p className="text-sm font-bold text-slate-900 dark:text-slate-100 truncate">
                {displayName}
              </p>
              <p className="text-xs text-slate-500 dark:text-slate-400 truncate">
                {user?.email || 'User Account'}
              </p>
              <span
                className={`mt-1 inline-flex items-center gap-1 px-1.5 py-0.2 rounded-full text-[9px] font-semibold border ${getRoleBadgeStyle(
                  user?.role
                )}`}
              >
                <span className="w-1.5 h-1.5 rounded-full bg-emerald-500" />
                {user?.role || 'CUSTOMER'}
              </span>
            </div>
          </div>

          <nav aria-label="Mobile Navigation" className="space-y-1">
            <NavLink
              to="/dashboard"
              onClick={() => setMobileNavOpen(false)}
              className={mobileNavLinkClass}
            >
              <LayoutDashboard className="w-4 h-4 text-indigo-600" />
              <span>Dashboard</span>
            </NavLink>
            <NavLink
              to="/tickets"
              end
              onClick={() => setMobileNavOpen(false)}
              className={mobileNavLinkClass}
            >
              <TicketIcon className="w-4 h-4 text-indigo-600" />
              <span>{ticketsLabel}</span>
            </NavLink>
            {user?.role !== 'ADMIN' && (
              <NavLink
                to="/tickets/new"
                onClick={() => setMobileNavOpen(false)}
                className={mobileNavLinkClass}
              >
                <PlusCircle className="w-4 h-4 text-indigo-600" />
                <span>Submit Ticket</span>
              </NavLink>
            )}
            <NavLink
              to="/notifications"
              onClick={() => setMobileNavOpen(false)}
              className={mobileNavLinkClass}
            >
              <Bell className="w-4 h-4 text-indigo-600" />
              <span>Notifications</span>
            </NavLink>
            {user?.role === 'ADMIN' && (
              <NavLink
                to="/admin/agent-requests"
                onClick={() => setMobileNavOpen(false)}
                className={mobileNavLinkClass}
              >
                <UserCheck className="w-4 h-4 text-indigo-600" />
                <span>Agent Requests</span>
              </NavLink>
            )}

            <div className="pt-2 border-t border-slate-100 dark:border-slate-800" />

            <NavLink
              to="/profile"
              onClick={() => setMobileNavOpen(false)}
              className={mobileNavLinkClass}
            >
              <User className="w-4 h-4 text-slate-400" />
              <span>Profile</span>
            </NavLink>
            <NavLink
              to="/change-password"
              onClick={() => setMobileNavOpen(false)}
              className={mobileNavLinkClass}
            >
              <KeyRound className="w-4 h-4 text-slate-400" />
              <span>Change Password</span>
            </NavLink>
            <button
              type="button"
              disabled={isLoggingOut}
              onClick={() => void handleLogout()}
              className="w-full flex items-center gap-2 px-3 py-2 text-xs font-medium text-rose-600 dark:text-rose-400 rounded-lg hover:bg-rose-50 dark:hover:bg-rose-950/40 cursor-pointer transition-colors disabled:opacity-50 disabled:cursor-not-allowed"
            >
              <LogOut className="w-4 h-4 text-rose-500" aria-hidden="true" />
              <span>{isLoggingOut ? 'Signing out...' : 'Sign Out'}</span>
            </button>
          </nav>
        </div>
      )}
    </header>
  );
}
