import { Link } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';

interface AppFooterUser {
  role?: string;
  name?: string;
  email?: string;
}

interface AppFooterProps {
  user?: AppFooterUser | null;
}

export function AppFooter({ user: propUser }: AppFooterProps = {}) {
  const auth = useAuth();
  const currentUser = propUser !== undefined ? propUser : auth?.user;

  const ticketsLabel =
    currentUser?.role === 'AGENT'
      ? 'Assigned Tickets'
      : currentUser?.role === 'ADMIN'
      ? 'All Tickets'
      : 'My Tickets';

  const currentYear = new Date().getFullYear();

  return (
    <footer className="mt-auto border-t border-slate-200/80 dark:border-slate-800 bg-white dark:bg-slate-900 py-8 transition-colors">
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
        <div className="flex flex-col sm:flex-row items-center justify-between gap-4 pb-6 border-b border-slate-100 dark:border-slate-800">
          {/* Brand Title & Product Summary (Strictly Text-Only) */}
          <div className="flex items-center">
            <div className="text-center sm:text-left">
              <span className="text-sm font-bold text-slate-900 dark:text-slate-100 tracking-tight">
                AI Support Platform
              </span>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                Intelligent ticket classification and support workflow automation
              </p>
            </div>
          </div>

          {/* Quick Links with Strict Authentic Routes */}
          <nav
            aria-label="Footer Navigation"
            className="flex flex-wrap items-center justify-center gap-5 sm:gap-6 text-xs font-semibold text-slate-600 dark:text-slate-300"
          >
            <Link
              to="/dashboard"
              className="hover:text-indigo-600 dark:hover:text-indigo-400 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
            >
              Dashboard
            </Link>
            <Link
              to="/tickets"
              className="hover:text-indigo-600 dark:hover:text-indigo-400 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
            >
              {ticketsLabel}
            </Link>
            {currentUser?.role !== 'ADMIN' && (
              <Link
                to="/tickets/new"
                className="hover:text-indigo-600 dark:hover:text-indigo-400 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
              >
                Submit Ticket
              </Link>
            )}
            {currentUser?.role === 'ADMIN' && (
              <Link
                to="/admin/agent-requests"
                className="hover:text-indigo-600 dark:hover:text-indigo-400 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
              >
                Agent Requests
              </Link>
            )}
            <Link
              to="/notifications"
              className="hover:text-indigo-600 dark:hover:text-indigo-400 focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm transition-colors"
            >
              Notifications
            </Link>
          </nav>
        </div>

        {/* Dynamic Copyright & Value Proposition */}
        <div className="pt-6 flex flex-col sm:flex-row items-center justify-between gap-2 text-xs text-slate-400 dark:text-slate-500 text-center sm:text-left">
          <p>
            &copy; {currentYear} AI Support Platform. All rights reserved.
          </p>
          <p className="font-medium text-slate-500 dark:text-slate-400">
            Smarter Support. Faster Resolutions.
          </p>
        </div>
      </div>
    </footer>
  );
}
