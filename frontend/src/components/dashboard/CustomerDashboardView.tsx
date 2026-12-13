import { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import {
  Ticket,
  PlusCircle,
  ArrowRight,
  Clock,
  RefreshCw,
  Inbox,
  AlertCircle,
  Sparkles,
  Zap,
  CheckCircle2,
  FileText,
  Search,
  Users,
  Shield,
  Bot,
  MessageSquare,
} from 'lucide-react';
import { StatusBadge } from '@/components/badges/StatusBadge';
import { PriorityBadge } from '@/components/badges/PriorityBadge';
import { CategoryBadge } from '@/components/badges/CategoryBadge';
import { getTicketsApi, getTicketStatsApi } from '@/lib/api/tickets';
import type { TicketResponse } from '@/types/ticket.types';
import { formatDistanceToNow, parseISO } from 'date-fns';

export interface DashboardUser {
  name: string;
  email: string;
  role: string;
  userId?: number;
}

export interface TicketStats {
  total: number;
  open: number;
  inProgress: number;
  resolved: number;
}

export interface CustomerDashboardViewProps {
  user: DashboardUser;
  isPreview?: boolean;
  initialStats?: TicketStats;
  initialTickets?: TicketResponse[];
}

export function CustomerDashboardView({
  user,
  isPreview = false,
  initialStats,
  initialTickets,
}: CustomerDashboardViewProps) {
  // Statistics states
  const [stats, setStats] = useState<TicketStats | null>(initialStats ?? null);
  const [isLoadingStats, setIsLoadingStats] = useState<boolean>(
    !initialStats && !isPreview
  );
  const [statsError, setStatsError] = useState<boolean>(false);

  // Recent tickets states
  const [recentTickets, setRecentTickets] = useState<TicketResponse[]>(
    initialTickets ?? []
  );
  const [isLoadingTickets, setIsLoadingTickets] = useState<boolean>(
    !initialTickets && !isPreview
  );
  const [ticketsError, setTicketsError] = useState<boolean>(false);

  // Data fetching callback
  const loadDashboardData = useCallback(async () => {
    if (isPreview) return;

    setIsLoadingStats(true);
    setIsLoadingTickets(true);
    setStatsError(false);
    setTicketsError(false);

    const statsPromise = getTicketStatsApi()
      .then((statsRes) => {
        setStats(statsRes);
      })
      .catch(() => {
        setStatsError(true);
      })
      .finally(() => {
        setIsLoadingStats(false);
      });

    const ticketsPromise = getTicketsApi({
      page: 0,
      size: 5,
      sortBy: 'createdAt',
      direction: 'desc',
    })
      .then((allTicketsRes) => {
        setRecentTickets(allTicketsRes.content);
      })
      .catch(() => {
        setTicketsError(true);
      })
      .finally(() => {
        setIsLoadingTickets(false);
      });

    await Promise.allSettled([statsPromise, ticketsPromise]);
  }, [isPreview]);

  // Initial fetch on mount
  useEffect(() => {
    if (!initialStats || !initialTickets) {
      loadDashboardData();
    }
  }, [initialStats, initialTickets, loadDashboardData]);

  // Safe time formatting helper
  const formatTimeAgo = (dateStr: string) => {
    try {
      return formatDistanceToNow(parseISO(dateStr), { addSuffix: true });
    } catch {
      return dateStr;
    }
  };

  const displayName = user.name?.trim() || 'Customer';
  const ticketsLabel =
    user.role === 'AGENT'
      ? 'Assigned Tickets'
      : user.role === 'ADMIN'
      ? 'All Tickets'
      : 'My Tickets';

  return (
    <div className="flex-1 max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 w-full font-sans text-slate-800 dark:text-slate-200 antialiased selection:bg-indigo-100 selection:text-indigo-900">
      {/* ======================================================================= */}
      {/* A. HERO SECTION WITH ROBOT ILLUSTRATION & FLOATING CALLOUTS             */}
      {/* ======================================================================= */}
        <section
          aria-labelledby="welcome-heading"
          className="relative overflow-hidden rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/90 dark:border-slate-800 p-6 sm:p-8 lg:p-8 mb-8 shadow-card"
        >
          {/* Subtle Ambient Decorative Gradients */}
          <div
            className="absolute -top-24 -left-24 w-72 h-72 rounded-full bg-indigo-50/60 dark:bg-indigo-950/20 blur-3xl pointer-events-none"
            aria-hidden="true"
          />
          <div
            className="absolute -bottom-24 -right-24 w-72 h-72 rounded-full bg-blue-50/60 dark:bg-blue-950/20 blur-3xl pointer-events-none"
            aria-hidden="true"
          />

          <div className="relative z-10 grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-10 items-center">
            {/* Left Column: Heading, Product Description, Supporting Copy, Primary Action */}
            <div className="lg:col-span-6 space-y-4 text-left">
              <div className="inline-flex items-center px-3 py-1 rounded-full bg-indigo-50 dark:bg-indigo-950/60 border border-indigo-100 dark:border-indigo-800/60 text-indigo-700 dark:text-indigo-300 text-xs font-semibold">
                <span>Support Platform</span>
              </div>

              <div>
                <h1
                  id="welcome-heading"
                  className="text-2xl sm:text-3xl lg:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight leading-tight"
                >
                  Welcome back,{' '}
                  <span className="text-indigo-600 dark:text-indigo-400 break-words">
                    {displayName}!
                  </span>
                </h1>
                <p className="mt-1 text-sm sm:text-base font-medium text-slate-700 dark:text-slate-300">
                  AI-Powered Support Ticket Management Platform
                </p>
              </div>

              <p className="text-xs sm:text-sm text-slate-600 dark:text-slate-400 max-w-xl leading-relaxed">
                Create, track, and resolve your support requests with automated classification and intelligent priority suggestions designed for fast, streamlined assistance.
              </p>

              <div className="pt-2 flex flex-wrap items-center gap-3">
                {user.role !== 'ADMIN' && (
                  <Link
                    to="/tickets/new"
                    className="inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg text-xs sm:text-sm font-semibold bg-indigo-600 hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 text-white shadow-sm transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 active:scale-[0.98]"
                  >
                    <PlusCircle className="w-4 h-4" aria-hidden="true" />
                    <span>Submit Ticket</span>
                  </Link>
                )}
                <Link
                  to="/tickets"
                  className="inline-flex items-center justify-center gap-1.5 px-3.5 py-2.5 rounded-lg text-xs sm:text-sm font-semibold text-slate-700 dark:text-slate-300 hover:text-slate-900 dark:hover:text-slate-100 hover:bg-slate-100 dark:hover:bg-slate-800/80 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
                >
                  <span>{ticketsLabel}</span>
                  <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
                </Link>
              </div>
            </div>

            {/* Right Column: AI Assistant Composition & 4 Floating Feature Callouts */}
            <div className="lg:col-span-6 flex flex-col items-center justify-center space-y-4">
              {/* Restored Custom High-Fidelity Vector Robot Assistant */}
              <div className="relative w-40 sm:w-48 h-40 sm:h-48 flex items-center justify-center select-none">
                <svg
                  viewBox="0 0 240 220"
                  fill="none"
                  xmlns="http://www.w3.org/2000/svg"
                  className="w-full h-full drop-shadow-md"
                  aria-hidden="true"
                >
                  <defs>
                    <radialGradient id="botBackglowRefined" cx="50%" cy="46%" r="50%">
                      <stop offset="0%" stopColor="#6366F1" stopOpacity="0.25" />
                      <stop offset="65%" stopColor="#818CF8" stopOpacity="0.12" />
                      <stop offset="100%" stopColor="#C084FC" stopOpacity="0" />
                    </radialGradient>
                    <radialGradient id="botShadowRefined" cx="50%" cy="50%" r="50%">
                      <stop offset="0%" stopColor="#0F172A" stopOpacity="0.25" />
                      <stop offset="100%" stopColor="#0F172A" stopOpacity="0" />
                    </radialGradient>
                    <linearGradient id="botHeadGradRefined" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" stopColor="#FFFFFF" />
                      <stop offset="70%" stopColor="#F8FAFC" />
                      <stop offset="100%" stopColor="#E2E8F0" />
                    </linearGradient>
                    <linearGradient id="botEarGradRefined" x1="0%" y1="0%" x2="0%" y2="100%">
                      <stop offset="0%" stopColor="#38BDF8" />
                      <stop offset="100%" stopColor="#4F46E5" />
                    </linearGradient>
                    <linearGradient id="botVisorGradRefined" x1="0%" y1="0%" x2="0%" y2="100%">
                      <stop offset="0%" stopColor="#090D16" />
                      <stop offset="50%" stopColor="#0F172A" />
                      <stop offset="100%" stopColor="#1E293B" />
                    </linearGradient>
                    <linearGradient id="botEyeGlowRefined" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" stopColor="#67E8F9" />
                      <stop offset="100%" stopColor="#38BDF8" />
                    </linearGradient>
                    <linearGradient id="botBodyGradRefined" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" stopColor="#FFFFFF" />
                      <stop offset="60%" stopColor="#F8FAFC" />
                      <stop offset="100%" stopColor="#E2E8F0" />
                    </linearGradient>
                    <linearGradient id="laptopLidGradRefined" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" stopColor="#4F46E5" />
                      <stop offset="50%" stopColor="#4338CA" />
                      <stop offset="100%" stopColor="#3730A3" />
                    </linearGradient>
                    <linearGradient id="laptopScreenGradRefined" x1="0%" y1="0%" x2="0%" y2="100%">
                      <stop offset="0%" stopColor="#0F172A" />
                      <stop offset="100%" stopColor="#1E293B" />
                    </linearGradient>
                    <linearGradient id="laptopBaseGradRefined" x1="0%" y1="0%" x2="100%" y2="0%">
                      <stop offset="0%" stopColor="#94A3B8" />
                      <stop offset="50%" stopColor="#CBD5E1" />
                      <stop offset="100%" stopColor="#94A3B8" />
                    </linearGradient>
                  </defs>

                  {/* Ground Contact Shadow */}
                  <ellipse cx="120" cy="204" rx="76" ry="7" fill="url(#botShadowRefined)" />

                  {/* Ambient Soft Backglow */}
                  <circle cx="120" cy="98" r="88" fill="url(#botBackglowRefined)" />

                  {/* Antenna stem and glowing orb */}
                  <line
                    x1="120"
                    y1="36"
                    x2="120"
                    y2="18"
                    stroke="#38BDF8"
                    strokeWidth="4"
                    strokeLinecap="round"
                  />
                  <circle cx="120" cy="14" r="6" fill="#38BDF8" />
                  <circle cx="120" cy="14" r="9" stroke="#67E8F9" strokeWidth="1.5" strokeOpacity="0.5" />
                  <circle cx="118.5" cy="12.5" r="2" fill="#FFFFFF" />

                  {/* Head Ear Pods (Left & Right) */}
                  <rect x="46" y="62" width="14" height="34" rx="7" fill="url(#botEarGradRefined)" />
                  <rect x="48" y="68" width="10" height="22" rx="5" fill="#0284C7" />
                  <rect x="180" y="62" width="14" height="34" rx="7" fill="url(#botEarGradRefined)" />
                  <rect x="182" y="68" width="10" height="22" rx="5" fill="#0284C7" />

                  {/* Head Chassis */}
                  <rect
                    x="56"
                    y="32"
                    width="128"
                    height="92"
                    rx="32"
                    fill="url(#botHeadGradRefined)"
                    stroke="#CBD5E1"
                    strokeWidth="2"
                  />

                  {/* Head Gloss / Highlight strip */}
                  <path
                    d="M 74 36 Q 120 40 166 36"
                    stroke="#FFFFFF"
                    strokeWidth="2.5"
                    strokeLinecap="round"
                    strokeOpacity="0.8"
                  />

                  {/* Face Visor Screen */}
                  <rect
                    x="68"
                    y="44"
                    width="104"
                    height="68"
                    rx="24"
                    fill="url(#botVisorGradRefined)"
                    stroke="#334155"
                    strokeWidth="1.5"
                  />

                  {/* Visor Glare Curve */}
                  <path
                    d="M 78 50 Q 120 54 158 58"
                    stroke="#FFFFFF"
                    strokeWidth="1.5"
                    strokeLinecap="round"
                    strokeOpacity="0.25"
                  />

                  {/* Left Friendly Glowing Eye */}
                  <g>
                    <rect x="86" y="62" width="20" height="24" rx="10" fill="url(#botEyeGlowRefined)" />
                    <circle cx="94" cy="69" r="3.5" fill="#FFFFFF" />
                    <circle cx="99" cy="77" r="1.5" fill="#FFFFFF" />
                  </g>

                  {/* Right Friendly Glowing Eye */}
                  <g>
                    <rect x="134" y="62" width="20" height="24" rx="10" fill="url(#botEyeGlowRefined)" />
                    <circle cx="142" cy="69" r="3.5" fill="#FFFFFF" />
                    <circle cx="147" cy="77" r="1.5" fill="#FFFFFF" />
                  </g>

                  {/* Cheerful Rosy Cheeks */}
                  <ellipse cx="80" cy="88" rx="5" ry="2.5" fill="#38BDF8" fillOpacity="0.3" />
                  <ellipse cx="160" cy="88" rx="5" ry="2.5" fill="#38BDF8" fillOpacity="0.3" />

                  {/* Warm Curved Smile */}
                  <path
                    d="M 112 91 Q 120 100 128 91"
                    stroke="#38BDF8"
                    strokeWidth="3.2"
                    strokeLinecap="round"
                    fill="none"
                  />

                  {/* Neck Joint */}
                  <rect x="108" y="122" width="24" height="10" rx="3" fill="#64748B" />
                  <rect x="112" y="124" width="16" height="3" rx="1.5" fill="#38BDF8" />

                  {/* Torso Chassis */}
                  <rect
                    x="76"
                    y="130"
                    width="88"
                    height="54"
                    rx="22"
                    fill="url(#botBodyGradRefined)"
                    stroke="#CBD5E1"
                    strokeWidth="1.5"
                  />

                  {/* Chest AI Core Emblem */}
                  <circle cx="120" cy="148" r="9" fill="#0F172A" />
                  <circle cx="120" cy="148" r="6" fill="#38BDF8" />
                  <circle cx="120" cy="148" r="2.5" fill="#FFFFFF" />

                  {/* Shoulders / Upper Arms */}
                  <path
                    d="M 76 138 C 65 146 62 165 72 176"
                    stroke="#CBD5E1"
                    strokeWidth="9"
                    strokeLinecap="round"
                  />
                  <path
                    d="M 164 138 C 175 146 178 165 168 176"
                    stroke="#CBD5E1"
                    strokeWidth="9"
                    strokeLinecap="round"
                  />

                  {/* Modern Laptop Deck & Screen */}
                  <path
                    d="M 68 156 L 172 156 L 164 192 L 76 192 Z"
                    fill="url(#laptopLidGradRefined)"
                    stroke="#3730A3"
                    strokeWidth="1.2"
                  />
                  <rect
                    x="78"
                    y="160"
                    width="84"
                    height="28"
                    rx="3"
                    fill="url(#laptopScreenGradRefined)"
                  />
                  <line x1="84" y1="168" x2="114" y2="168" stroke="#38BDF8" strokeWidth="2" strokeLinecap="round" />
                  <line x1="84" y1="174" x2="104" y2="174" stroke="#818CF8" strokeWidth="2" strokeLinecap="round" />
                  <circle cx="146" cy="172" r="5" fill="#38BDF8" />
                  <circle cx="146" cy="172" r="2" fill="#FFFFFF" />

                  {/* Laptop Base Deck */}
                  <path
                    d="M 58 193 L 182 193 L 176 202 L 64 202 Z"
                    fill="url(#laptopBaseGradRefined)"
                    stroke="#64748B"
                    strokeWidth="1"
                  />
                  <rect x="108" y="195" width="24" height="5" rx="1.5" fill="#94A3B8" />

                  {/* Typing Hands */}
                  <ellipse cx="80" cy="191" rx="8" ry="6" fill="#F8FAFC" stroke="#94A3B8" strokeWidth="1.2" />
                  <ellipse cx="160" cy="191" rx="8" ry="6" fill="#F8FAFC" stroke="#94A3B8" strokeWidth="1.2" />
                </svg>
              </div>

              {/* 4 Feature Callouts Grid with Staggered Entrance & Interactive Hover Elevation */}
              <div className="w-full grid grid-cols-1 sm:grid-cols-2 gap-2.5 sm:gap-3">
                {/* Callout 1: AI Classifies — Your ticket */}
                <div className="hero-callout-1 flex items-center gap-2.5 p-2.5 rounded-xl bg-slate-50/90 dark:bg-slate-800/70 border border-slate-200/80 dark:border-slate-700/80 shadow-xs hover:border-indigo-300 dark:hover:border-indigo-600 hover:shadow-sm transition-all duration-200">
                  <div className="w-8 h-8 rounded-lg bg-indigo-100 dark:bg-indigo-950/80 flex items-center justify-center text-indigo-600 dark:text-indigo-400 shrink-0">
                    <Sparkles className="w-3.5 h-3.5" />
                  </div>
                  <div className="text-left min-w-0">
                    <p className="text-xs font-bold text-slate-900 dark:text-slate-100 truncate">
                      AI Classifies
                    </p>
                    <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                      Your ticket
                    </p>
                  </div>
                </div>

                {/* Callout 2: Smart Priority — Suggested priority (Restrained highlight) */}
                <div className="hero-callout-2 flex items-center gap-2.5 p-2.5 rounded-xl bg-sky-50/70 dark:bg-sky-950/40 border border-sky-200/80 dark:border-sky-800/70 shadow-xs hover:border-sky-400 dark:hover:border-sky-600 hover:shadow-sm transition-all duration-200">
                  <div className="w-8 h-8 rounded-lg bg-sky-100 dark:bg-sky-900/60 flex items-center justify-center text-sky-600 dark:text-sky-300 shrink-0">
                    <Zap className="w-3.5 h-3.5" />
                  </div>
                  <div className="text-left min-w-0">
                    <p className="text-xs font-bold text-sky-950 dark:text-sky-100 truncate">
                      Smart Priority
                    </p>
                    <p className="text-[11px] text-sky-700/80 dark:text-sky-300/80 truncate">
                      Suggested priority
                    </p>
                  </div>
                </div>

                {/* Callout 3: Faster Resolution — Streamlined support */}
                <div className="hero-callout-3 flex items-center gap-2.5 p-2.5 rounded-xl bg-slate-50/90 dark:bg-slate-800/70 border border-slate-200/80 dark:border-slate-700/80 shadow-xs hover:border-emerald-300 dark:hover:border-emerald-600 hover:shadow-sm transition-all duration-200">
                  <div className="w-8 h-8 rounded-lg bg-emerald-100 dark:bg-emerald-950/80 flex items-center justify-center text-emerald-600 dark:text-emerald-400 shrink-0">
                    <CheckCircle2 className="w-3.5 h-3.5" />
                  </div>
                  <div className="text-left min-w-0">
                    <p className="text-xs font-bold text-slate-900 dark:text-slate-100 truncate">
                      Faster Resolution
                    </p>
                    <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                      Streamlined support
                    </p>
                  </div>
                </div>

                {/* Callout 4: Your Support — Simplified experience */}
                <div className="hero-callout-4 flex items-center gap-2.5 p-2.5 rounded-xl bg-slate-50/90 dark:bg-slate-800/70 border border-slate-200/80 dark:border-slate-700/80 shadow-xs hover:border-purple-300 dark:hover:border-purple-600 hover:shadow-sm transition-all duration-200">
                  <div className="w-8 h-8 rounded-lg bg-purple-100 dark:bg-purple-950/80 flex items-center justify-center text-purple-600 dark:text-purple-400 shrink-0">
                    <MessageSquare className="w-3.5 h-3.5" />
                  </div>
                  <div className="text-left min-w-0">
                    <p className="text-xs font-bold text-slate-900 dark:text-slate-100 truncate">
                      Your Support
                    </p>
                    <p className="text-[11px] text-slate-500 dark:text-slate-400 truncate">
                      Simplified experience
                    </p>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* Global Stats Error Notification (if failed) */}
        {statsError && (
          <div
            role="alert"
            className="mb-6 p-4 rounded-xl bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800/70 flex items-center justify-between gap-3 text-amber-800 dark:text-amber-200 transition-colors"
          >
            <div className="flex items-center gap-2.5">
              <AlertCircle className="w-5 h-5 text-amber-600 dark:text-amber-400 shrink-0" aria-hidden="true" />
              <p className="text-sm font-medium">
                Unable to load current ticket statistics. Please check your
                connection.
              </p>
            </div>
            <button
              type="button"
              onClick={loadDashboardData}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-semibold rounded-lg bg-amber-100 hover:bg-amber-200 dark:bg-amber-900/60 dark:hover:bg-amber-800/70 text-amber-900 dark:text-amber-100 transition-colors shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 cursor-pointer"
            >
              <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Retry</span>
            </button>
          </div>
        )}

        {/* ======================================================================= */}
        {/* B. FOUR TICKET STATISTICS CARDS (EXACT PASTEL COLOR PALETTE)            */}
        {/* ======================================================================= */}
        <section
          aria-label="Ticket Overview Statistics"
          className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5 mb-8"
        >
          {/* Card 1: TOTAL TICKETS (Pastel Lavender) */}
          <div className="rounded-2xl bg-[#faf5ff] dark:bg-slate-900 border border-purple-100/90 dark:border-purple-900/50 p-6 shadow-xs dark:shadow-card transition-all hover:shadow-md">
            <div className="w-12 h-12 rounded-xl bg-[#f3e8ff] dark:bg-purple-950/70 text-purple-600 dark:text-purple-300 flex items-center justify-center mb-4">
              <Ticket className="w-6 h-6" aria-hidden="true" />
            </div>
            <span className="text-xs font-bold uppercase tracking-wider text-purple-700 dark:text-purple-300">
              Total Tickets
            </span>
            <div className="flex items-baseline gap-2 mt-1">
              {isLoadingStats ? (
                <div className="h-9 w-16 bg-purple-200/60 dark:bg-purple-900/50 rounded animate-pulse" />
              ) : statsError ? (
                <span
                  className="text-2xl font-bold text-slate-500 dark:text-slate-400"
                  title="Data unavailable"
                >
                  —
                </span>
              ) : (
                <span className="text-3xl sm:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight">
                  {stats?.total ?? 0}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              All support tickets created
            </p>
          </div>

          {/* Card 2: OPEN TICKETS (Pastel Warm Amber/Peach) */}
          <div className="rounded-2xl bg-[#fffbeb] dark:bg-slate-900 border border-amber-100/90 dark:border-amber-900/50 p-6 shadow-xs dark:shadow-card transition-all hover:shadow-md">
            <div className="w-12 h-12 rounded-xl bg-[#fef3c7] dark:bg-amber-950/70 text-amber-600 dark:text-amber-300 flex items-center justify-center mb-4">
              <Clock className="w-6 h-6" aria-hidden="true" />
            </div>
            <span className="text-xs font-bold uppercase tracking-wider text-amber-700 dark:text-amber-300">
              Open Tickets
            </span>
            <div className="flex items-baseline gap-2 mt-1">
              {isLoadingStats ? (
                <div className="h-9 w-16 bg-amber-200/60 dark:bg-amber-900/50 rounded animate-pulse" />
              ) : statsError ? (
                <span
                  className="text-2xl font-bold text-slate-500 dark:text-slate-400"
                  title="Data unavailable"
                >
                  —
                </span>
              ) : (
                <span className="text-3xl sm:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight">
                  {stats?.open ?? 0}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Awaiting agent review
            </p>
          </div>

          {/* Card 3: IN PROGRESS (Pastel Sky Blue) */}
          <div className="rounded-2xl bg-[#f0f9ff] dark:bg-slate-900 border border-sky-100/90 dark:border-sky-900/50 p-6 shadow-xs dark:shadow-card transition-all hover:shadow-md">
            <div className="w-12 h-12 rounded-xl bg-[#e0f2fe] dark:bg-sky-950/70 text-sky-600 dark:text-sky-300 flex items-center justify-center mb-4">
              <RefreshCw className="w-6 h-6" aria-hidden="true" />
            </div>
            <span className="text-xs font-bold uppercase tracking-wider text-sky-700 dark:text-sky-300">
              In Progress
            </span>
            <div className="flex items-baseline gap-2 mt-1">
              {isLoadingStats ? (
                <div className="h-9 w-16 bg-sky-200/60 dark:bg-sky-900/50 rounded animate-pulse" />
              ) : statsError ? (
                <span
                  className="text-2xl font-bold text-slate-500 dark:text-slate-400"
                  title="Data unavailable"
                >
                  —
                </span>
              ) : (
                <span className="text-3xl sm:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight">
                  {stats?.inProgress ?? 0}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Currently being investigated
            </p>
          </div>

          {/* Card 4: RESOLVED (Pastel Mint Green) */}
          <div className="rounded-2xl bg-[#f0fdf4] dark:bg-slate-900 border border-emerald-100/90 dark:border-emerald-900/50 p-6 shadow-xs dark:shadow-card transition-all hover:shadow-md">
            <div className="w-12 h-12 rounded-xl bg-[#dcfce7] dark:bg-emerald-950/70 text-emerald-600 dark:text-emerald-300 flex items-center justify-center mb-4">
              <CheckCircle2 className="w-6 h-6" aria-hidden="true" />
            </div>
            <span className="text-xs font-bold uppercase tracking-wider text-emerald-700 dark:text-emerald-300">
              Resolved
            </span>
            <div className="flex items-baseline gap-2 mt-1">
              {isLoadingStats ? (
                <div className="h-9 w-16 bg-emerald-200/60 dark:bg-emerald-900/50 rounded animate-pulse" />
              ) : statsError ? (
                <span
                  className="text-2xl font-bold text-slate-500 dark:text-slate-400"
                  title="Data unavailable"
                >
                  —
                </span>
              ) : (
                <span className="text-3xl sm:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight">
                  {stats?.resolved ?? 0}
                </span>
              )}
            </div>
            <p className="mt-1 text-xs text-slate-500 dark:text-slate-400">
              Successfully completed
            </p>
          </div>
        </section>

        {/* ======================================================================= */}
        {/* C. TWO ILLUSTRATED QUICK-ACTION CARDS                                   */}
        {/* ======================================================================= */}
        <section
          aria-label="Quick Actions"
          className={`grid ${
            user.role === 'ADMIN' ? 'grid-cols-1' : 'grid-cols-1 md:grid-cols-2'
          } gap-5 mb-8`}
        >
          {/* Action Card 1: View Support Tickets */}
          <div className="rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/90 dark:border-slate-800 p-6 shadow-xs dark:shadow-card hover:shadow-md transition-all flex flex-col justify-between">
            <div className="flex items-start gap-4">
              {/* Document + Magnifying Glass Icon Box */}
              <div className="w-14 h-14 rounded-2xl bg-purple-100/70 dark:bg-purple-950/60 text-purple-600 dark:text-purple-300 flex items-center justify-center shrink-0">
                <div className="relative">
                  <FileText className="w-7 h-7" aria-hidden="true" />
                  <Search
                    className="w-4 h-4 text-purple-700 dark:text-purple-300 absolute -bottom-1 -right-1 bg-purple-100 dark:bg-slate-900 rounded-full"
                    aria-hidden="true"
                  />
                </div>
              </div>
              <div>
                <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">
                  {user.role === 'AGENT'
                    ? 'View Assigned Tickets'
                    : user.role === 'ADMIN'
                    ? 'View All Tickets'
                    : 'View My Support Tickets'}
                </h2>
                <p className="mt-1 text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                  {user.role === 'AGENT'
                    ? 'Manage, track, and resolve tickets currently assigned to you.'
                    : user.role === 'ADMIN'
                    ? 'Monitor, filter, and inspect all support tickets across the platform.'
                    : 'Search and filter your submitted tickets by status or priority.'}
                </p>
              </div>
            </div>
            <div className="mt-6">
              <Link
                to="/tickets"
                className="w-full inline-flex items-center justify-center gap-2 py-3 px-4 rounded-xl text-sm font-semibold bg-indigo-50 hover:bg-indigo-100 dark:bg-indigo-950/60 dark:hover:bg-indigo-900/60 text-indigo-700 dark:text-indigo-300 border border-indigo-200/80 dark:border-indigo-800/60 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
              >
                <Ticket className="w-4 h-4" aria-hidden="true" />
                <span>
                  {user.role === 'AGENT'
                    ? 'View Assigned Tickets'
                    : user.role === 'ADMIN'
                    ? 'View All Tickets'
                    : 'View Tickets'}
                </span>
                <ArrowRight className="w-4 h-4" aria-hidden="true" />
              </Link>
            </div>
          </div>

          {/* Action Card 2: Submit a New Ticket (Visible for CUSTOMER and AGENT, hidden for ADMIN) */}
          {user.role !== 'ADMIN' && (
            <div className="rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/90 dark:border-slate-800 p-6 shadow-xs dark:shadow-card hover:shadow-md transition-all flex flex-col justify-between">
              <div className="flex items-start gap-4">
                {/* Document + Plus Badge Icon Box */}
                <div className="w-14 h-14 rounded-2xl bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-300 flex items-center justify-center shrink-0">
                  <div className="relative">
                    <FileText className="w-7 h-7" aria-hidden="true" />
                    <PlusCircle
                      className="w-4 h-4 text-indigo-700 dark:text-indigo-300 absolute -bottom-1 -right-1 bg-white dark:bg-slate-900 rounded-full"
                      aria-hidden="true"
                    />
                  </div>
                </div>
                <div>
                  <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">
                    Submit a New Ticket
                  </h2>
                  <p className="mt-1 text-sm text-slate-600 dark:text-slate-400 leading-relaxed">
                    Create a support ticket for an issue or request.
                  </p>
                </div>
              </div>
              <div className="mt-6">
                <Link
                  to="/tickets/new"
                  className="w-full inline-flex items-center justify-center gap-2 py-3 px-4 rounded-xl text-sm font-semibold bg-indigo-600 hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 text-white shadow-sm transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
                >
                  <PlusCircle className="w-4 h-4" aria-hidden="true" />
                  <span>Create Ticket</span>
                  <ArrowRight className="w-4 h-4" aria-hidden="true" />
                </Link>
              </div>
            </div>
          )}
        </section>

        {/* ======================================================================= */}
        {/* D. RECENT TICKETS SECTION                                               */}
        {/* ======================================================================= */}
        <section
          aria-labelledby="recent-tickets-heading"
          className="rounded-2xl bg-white dark:bg-slate-900 border border-slate-200/90 dark:border-slate-800 shadow-xs dark:shadow-card overflow-hidden mb-10 transition-colors"
        >
          {/* Header Bar */}
          <div className="p-5 sm:px-6 flex items-center justify-between border-b border-slate-100 dark:border-slate-800">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 rounded-xl bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-400 flex items-center justify-center shrink-0">
                <FileText className="w-5 h-5" aria-hidden="true" />
              </div>
              <div>
                <h2
                  id="recent-tickets-heading"
                  className="text-lg font-bold text-slate-900 dark:text-slate-100"
                >
                  Recent Tickets
                </h2>
                <p className="text-xs text-slate-500 dark:text-slate-400 mt-0.5">
                  Your latest support inquiries and current statuses
                </p>
              </div>
            </div>
            <Link
              to="/tickets"
              className="inline-flex items-center gap-1 text-sm font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 rounded-sm"
            >
              <span>View All</span>
              <ArrowRight className="w-4 h-4" aria-hidden="true" />
            </Link>
          </div>

          {/* Loading State */}
          {isLoadingTickets && (
            <div className="p-6 space-y-3" aria-label="Loading recent tickets">
              <div className="h-12 bg-slate-100/80 dark:bg-slate-800/80 rounded-lg animate-pulse" />
              <div className="h-12 bg-slate-100/80 dark:bg-slate-800/80 rounded-lg animate-pulse" />
              <div className="h-12 bg-slate-100/80 dark:bg-slate-800/80 rounded-lg animate-pulse" />
            </div>
          )}

          {/* Error State */}
          {!isLoadingTickets && ticketsError && (
            <div role="alert" className="p-8 text-center">
              <div className="w-12 h-12 rounded-full bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400 flex items-center justify-center mx-auto mb-3">
                <AlertCircle className="w-6 h-6" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                Failed to load recent tickets
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 max-w-sm mx-auto mt-1 mb-4">
                We encountered an error fetching your recent tickets. Please try
                again.
              </p>
              <button
                type="button"
                onClick={loadDashboardData}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 text-xs font-semibold rounded-lg bg-indigo-600 hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 text-white transition-colors shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900 cursor-pointer"
              >
                <RefreshCw className="w-3.5 h-3.5" aria-hidden="true" />
                <span>Retry Loading Tickets</span>
              </button>
            </div>
          )}

          {/* Empty State */}
          {!isLoadingTickets && !ticketsError && recentTickets.length === 0 && (
            <div className="p-10 text-center">
              <div className="w-14 h-14 rounded-2xl bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-400 flex items-center justify-center mx-auto mb-3.5 border border-indigo-100/60 dark:border-indigo-800/50">
                <Inbox className="w-7 h-7" aria-hidden="true" />
              </div>
              <h3 className="text-base font-bold text-slate-900 dark:text-slate-100">
                {user.role === 'AGENT'
                  ? 'No assigned tickets yet'
                  : 'No support tickets yet'}
              </h3>
              <p className="text-xs sm:text-sm text-slate-500 dark:text-slate-400 max-w-md mx-auto mt-1 mb-5">
                {user.role === 'AGENT'
                  ? 'Tickets assigned to your queue will appear here.'
                  : user.role === 'ADMIN'
                  ? 'Support tickets submitted across the platform will appear here.'
                  : "You haven't created any tickets yet. Submit a new ticket to get started with fast, automated support."}
              </p>
              {user.role === 'CUSTOMER' && (
                <Link
                  to="/tickets/new"
                  className="inline-flex items-center gap-2 px-4 py-2 rounded-lg text-xs sm:text-sm font-semibold bg-indigo-600 hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 text-white transition-colors shadow-xs focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
                >
                  <PlusCircle className="w-4 h-4" aria-hidden="true" />
                  <span>Create Your First Ticket</span>
                </Link>
              )}
            </div>
          )}

          {/* Populated Table for Desktop and Tablet (>=768px) */}
          {!isLoadingTickets && !ticketsError && recentTickets.length > 0 && (
            <div className="hidden md:block overflow-x-auto">
              <table
                aria-label="Recent support tickets"
                className="w-full text-left text-sm text-slate-600 dark:text-slate-300"
              >
                <caption className="sr-only">Recent support tickets</caption>
                <thead className="bg-slate-50/70 dark:bg-slate-800/50 text-[11px] font-bold uppercase tracking-wider text-slate-500 dark:text-slate-400 border-b border-slate-200/80 dark:border-slate-800">
                  <tr>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Ticket ID
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Title
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Status
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Priority
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Category
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6">
                      Created
                    </th>
                    <th scope="col" className="py-3.5 px-4 lg:px-6 text-right">
                      Action
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 dark:divide-slate-800">
                  {recentTickets.map((ticket) => (
                    <tr
                      key={ticket.id}
                      className="hover:bg-slate-50/70 dark:hover:bg-slate-800/40 transition-colors group"
                    >
                      <td className="py-4 px-4 lg:px-6 font-mono text-xs font-bold text-slate-900 dark:text-slate-100">
                        #{ticket.id}
                      </td>
                      <td className="py-4 px-4 lg:px-6">
                        <Link
                          to={`/tickets/${ticket.id}`}
                          className="font-semibold text-slate-900 dark:text-slate-100 group-hover:text-indigo-600 dark:group-hover:text-indigo-400 transition-colors line-clamp-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                        >
                          {ticket.title}
                        </Link>
                      </td>
                      <td className="py-4 px-4 lg:px-6">
                        <StatusBadge status={ticket.status} />
                      </td>
                      <td className="py-4 px-4 lg:px-6">
                        <PriorityBadge priority={ticket.priority} />
                      </td>
                      <td className="py-4 px-4 lg:px-6">
                        <CategoryBadge category={ticket.category} />
                      </td>
                      <td className="py-4 px-4 lg:px-6 text-xs text-slate-500 dark:text-slate-400 whitespace-nowrap">
                        {formatTimeAgo(ticket.createdAt)}
                      </td>
                      <td className="py-4 px-4 lg:px-6 text-right">
                        <Link
                          to={`/tickets/${ticket.id}`}
                          className="inline-flex items-center gap-1 text-xs font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                        >
                          <span>View</span>
                          <ArrowRight className="w-3.5 h-3.5" aria-hidden="true" />
                        </Link>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {/* Stacked Cards for Mobile and Narrow Viewports (<768px) */}
          {!isLoadingTickets && !ticketsError && recentTickets.length > 0 && (
            <div className="md:hidden divide-y divide-slate-100 dark:divide-slate-800">
              {recentTickets.map((ticket) => (
                <div key={ticket.id} className="p-4 space-y-2.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono text-xs font-bold text-slate-900 dark:text-slate-100">
                      #{ticket.id}
                    </span>
                    <StatusBadge status={ticket.status} />
                  </div>
                  <Link
                    to={`/tickets/${ticket.id}`}
                    className="block font-semibold text-sm text-slate-900 dark:text-slate-100 hover:text-indigo-600 dark:hover:text-indigo-400 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                  >
                    {ticket.title}
                  </Link>
                  <div className="flex flex-wrap items-center gap-2 pt-0.5">
                    <CategoryBadge category={ticket.category} />
                    <PriorityBadge priority={ticket.priority} />
                  </div>
                  <div className="flex items-center justify-between text-xs text-slate-500 dark:text-slate-400 pt-2 border-t border-slate-100 dark:border-slate-800">
                    <span>{formatTimeAgo(ticket.createdAt)}</span>
                    <Link
                      to={`/tickets/${ticket.id}`}
                      className="inline-flex items-center gap-1 font-semibold text-indigo-600 dark:text-indigo-400 hover:text-indigo-800 dark:hover:text-indigo-300 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 rounded-sm"
                    >
                      <span>View details</span>
                      <ArrowRight className="w-3 h-3" aria-hidden="true" />
                    </Link>
                  </div>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* ======================================================================= */}
        {/* E. "SUPPORT MADE SMARTER WITH AI" SECTION (WORKFLOW & FEATURES)         */}
        {/* ======================================================================= */}
        <section
          aria-labelledby="workflow-heading"
          className="rounded-3xl bg-gradient-to-b from-[#f8f9ff] via-[#f1edff] to-[#f8f9ff] dark:from-slate-900 dark:via-slate-900 dark:to-slate-900 border border-purple-100/60 dark:border-slate-800 p-6 sm:p-10 mb-10 shadow-xs dark:shadow-card transition-colors"
        >
          {/* Header */}
          <div className="text-left mb-8">
            <span className="inline-block px-3 py-1 rounded-full text-xs font-bold tracking-wider uppercase bg-purple-100 dark:bg-indigo-950/70 text-purple-700 dark:text-indigo-300 mb-3">
              How It Works
            </span>
            <h2
              id="workflow-heading"
              className="text-2xl sm:text-3xl lg:text-4xl font-extrabold text-slate-900 dark:text-slate-100 tracking-tight"
            >
              Support Made Smarter{' '}
              <span className="bg-gradient-to-r from-purple-600 to-indigo-600 dark:from-purple-400 dark:to-indigo-400 bg-clip-text text-transparent">
                with AI
              </span>
            </h2>
            <p className="mt-2 text-sm sm:text-base text-slate-600 dark:text-slate-400 max-w-2xl leading-relaxed">
              From submitting a ticket to getting a resolution, our AI-powered
              platform helps you every step of the way.
            </p>
          </div>

          {/* 4-Step Connected Workflow Diagram */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 sm:gap-6 items-stretch mb-10">
            {/* Step 1 */}
            <div className="relative rounded-2xl bg-white dark:bg-slate-800/80 p-5 shadow-sm border border-slate-100 dark:border-slate-700/80 text-center flex flex-col items-center justify-center h-full">
              <div className="w-12 h-12 rounded-xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex items-center justify-center mb-3">
                <FileText className="w-6 h-6" aria-hidden="true" />
              </div>
              <p className="text-xs sm:text-sm font-bold text-slate-900 dark:text-slate-100 leading-tight">
                Submit
                <br />
                Your Issue
              </p>
            </div>

            {/* Step 2 */}
            <div className="relative rounded-2xl bg-white dark:bg-slate-800/80 p-5 shadow-sm border border-slate-100 dark:border-slate-700/80 text-center flex flex-col items-center justify-center h-full">
              <div className="w-12 h-12 rounded-xl bg-purple-100 dark:bg-purple-950/60 text-purple-600 dark:text-purple-400 flex items-center justify-center mb-3">
                <Sparkles className="w-6 h-6" aria-hidden="true" />
              </div>
              <p className="text-xs sm:text-sm font-bold text-slate-900 dark:text-slate-100 leading-tight">
                AI Analyzes
                <br />
                and Categorizes
              </p>
            </div>

            {/* Step 3 (Truthful description: Available in the Agent Queue) */}
            <div className="relative rounded-2xl bg-white dark:bg-slate-800/80 p-5 shadow-sm border border-slate-100 dark:border-slate-700/80 text-center flex flex-col items-center justify-center h-full">
              <div className="w-12 h-12 rounded-xl bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 flex items-center justify-center mb-3">
                <Users className="w-6 h-6" aria-hidden="true" />
              </div>
              <p className="text-xs sm:text-sm font-bold text-slate-900 dark:text-slate-100 leading-tight">
                Available
                <br />
                in the Agent Queue
              </p>
            </div>

            {/* Step 4 */}
            <div className="relative rounded-2xl bg-white dark:bg-slate-800/80 p-5 shadow-sm border border-slate-100 dark:border-slate-700/80 text-center flex flex-col items-center justify-center h-full">
              <div className="w-12 h-12 rounded-xl bg-emerald-50 dark:bg-emerald-950/60 text-emerald-600 dark:text-emerald-400 flex items-center justify-center mb-3">
                <CheckCircle2 className="w-6 h-6" aria-hidden="true" />
              </div>
              <p className="text-xs sm:text-sm font-bold text-slate-900 dark:text-slate-100 leading-tight">
                Get
                <br />
                Resolution
              </p>
            </div>
          </div>

          {/* Four Compact Feature Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 sm:gap-5">
            {/* Feature 1 */}
            <div className="rounded-2xl bg-[#fafaff] dark:bg-slate-800/60 border border-indigo-100/70 dark:border-indigo-900/40 p-5 shadow-xs">
              <div className="w-10 h-10 rounded-xl bg-indigo-50 dark:bg-indigo-950/70 text-indigo-600 dark:text-indigo-400 flex items-center justify-center mb-3.5">
                <Bot className="w-5 h-5" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                AI-Powered Classification
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5 leading-relaxed">
                Automatically categorizes your ticket to get it to the right team
                faster.
              </p>
            </div>

            {/* Feature 2 */}
            <div className="rounded-2xl bg-[#f8fbff] dark:bg-slate-800/60 border border-blue-100/70 dark:border-blue-900/40 p-5 shadow-xs">
              <div className="w-10 h-10 rounded-xl bg-blue-50 dark:bg-blue-950/70 text-blue-600 dark:text-blue-400 flex items-center justify-center mb-3.5">
                <Zap className="w-5 h-5" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                Faster Response Times
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5 leading-relaxed">
                Reduces manual processing and helps resolve issues quickly.
              </p>
            </div>

            {/* Feature 3 */}
            <div className="rounded-2xl bg-[#f6fdf9] dark:bg-slate-800/60 border border-emerald-100/70 dark:border-emerald-900/40 p-5 shadow-xs">
              <div className="w-10 h-10 rounded-xl bg-emerald-50 dark:bg-emerald-950/70 text-emerald-600 dark:text-emerald-400 flex items-center justify-center mb-3.5">
                <Users className="w-5 h-5" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                Better Support Experience
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5 leading-relaxed">
                Connects you with the right team for accurate and relevant
                solutions.
              </p>
            </div>

            {/* Feature 4 (Truthful description: Role-based authorization & audit tracking) */}
            <div className="rounded-2xl bg-[#fffdf5] dark:bg-slate-800/60 border border-amber-100/70 dark:border-amber-900/40 p-5 shadow-xs">
              <div className="w-10 h-10 rounded-xl bg-amber-50 dark:bg-amber-950/70 text-amber-600 dark:text-amber-400 flex items-center justify-center mb-3.5">
                <Shield className="w-5 h-5" aria-hidden="true" />
              </div>
              <h3 className="text-sm font-bold text-slate-900 dark:text-slate-100">
                Secure &amp; Reliable
              </h3>
              <p className="text-xs text-slate-500 dark:text-slate-400 mt-1.5 leading-relaxed">
                Protected by role-based access controls and audit logging to
                help keep support requests secure.
              </p>
            </div>
          </div>
        </section>
    </div>
  );
}
