import { useState, useEffect, useCallback, useRef, type KeyboardEvent } from 'react';
import { useParams, Link, useNavigate } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import { getTicketByIdApi } from '@/lib/api/tickets';
import { getTicketCommentsApi } from '@/lib/api/comments';
import { getTicketAuditLogsApi } from '@/lib/api/audit';
import { getTicketAttachmentsApi } from '@/lib/api/attachments';
import type { TicketResponse } from '@/types/ticket.types';
import type { CommentResponse } from '@/types/comment.types';
import type { TicketAuditLogResponse } from '@/types/audit.types';
import type { AttachmentPageResponse } from '@/types/attachment.types';
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/Card';
import { StatusBadge } from '@/components/badges/StatusBadge';
import { PriorityBadge } from '@/components/badges/PriorityBadge';
import { CategoryBadge } from '@/components/badges/CategoryBadge';
import { Button } from '@/components/ui/Button';
import { StatusTransitionControl } from '@/components/tickets/StatusTransitionControl';
import { AssignAgentModal } from '@/components/tickets/AssignAgentModal';
import { DeleteTicketModal } from '@/components/tickets/DeleteTicketModal';
import { EditTicketModal } from '@/components/tickets/EditTicketModal';
import { CommentTimeline } from '@/components/tickets/CommentTimeline';
import { CommentForm } from '@/components/tickets/CommentForm';
import { AuditTimeline } from '@/components/tickets/AuditTimeline';
import { AttachmentsPanel } from '@/components/tickets/AttachmentsPanel';
import {
  ArrowLeft,
  Calendar,
  Clock,
  User,
  UserCheck,
  AlertCircle,
  ShieldAlert,
  HelpCircle,
  MessageSquare,
  History,
  Paperclip,
  Trash2,
  UserPlus,
  Pencil,
} from 'lucide-react';
import { formatSafeDate } from '@/lib/utils/date';

type ActiveTab = 'comments' | 'audit' | 'attachments';
const TAB_ORDER: ActiveTab[] = ['comments', 'audit', 'attachments'];
const DEFAULT_ATTACHMENT_PAGE_SIZE = 10;

export function TicketDetailPage() {
  const { id } = useParams<{ id: string }>();
  const { user } = useAuth();
  const navigate = useNavigate();

  const [ticket, setTicket] = useState<TicketResponse | null>(null);
  const [isLoadingTicket, setIsLoadingTicket] = useState<boolean>(true);
  const [errorStatus, setErrorStatus] = useState<number | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  // Comments state
  const [comments, setComments] = useState<CommentResponse[]>([]);
  const [isLoadingComments, setIsLoadingComments] = useState<boolean>(false);
  const [commentsError, setCommentsError] = useState<string | null>(null);

  // Audit logs state
  const [auditLogs, setAuditLogs] = useState<TicketAuditLogResponse[]>([]);
  const [isLoadingAudit, setIsLoadingAudit] = useState<boolean>(false);
  const [auditError, setAuditError] = useState<string | null>(null);

  // Attachments state (pre-fetched at ticket load and paginated here)
  const [attachmentsPage, setAttachmentsPage] = useState<AttachmentPageResponse | null>(null);
  const [attachmentPageIndex, setAttachmentPageIndex] = useState<number>(0);
  const [attachmentPageSize, setAttachmentPageSize] = useState<number>(DEFAULT_ATTACHMENT_PAGE_SIZE);
  const [isLoadingAttachments, setIsLoadingAttachments] = useState<boolean>(false);
  const [attachmentsError, setAttachmentsError] = useState<string | null>(null);

  // Tab navigation
  const [activeTab, setActiveTab] = useState<ActiveTab>('comments');

  // Modals state
  const [isAssignModalOpen, setIsAssignModalOpen] = useState(false);
  const [isDeleteModalOpen, setIsDeleteModalOpen] = useState(false);
  const [isEditModalOpen, setIsEditModalOpen] = useState(false);

  const isMountedRef = useRef(true);
  const ticketRequestSeqRef = useRef<number>(0);
  const attachmentRequestSeqRef = useRef<number>(0);
  const commentsRequestSeqRef = useRef<number>(0);
  const auditRequestSeqRef = useRef<number>(0);
  const currentTicketIdRef = useRef<number | undefined>(undefined);
  const tabButtonRefs = useRef<Record<ActiveTab, HTMLButtonElement | null>>({
    comments: null,
    audit: null,
    attachments: null,
  });

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      ticketRequestSeqRef.current += 1;
      attachmentRequestSeqRef.current += 1;
      commentsRequestSeqRef.current += 1;
      auditRequestSeqRef.current += 1;
    };
  }, []);

  // Fetch ticket details
  const fetchTicket = useCallback(async () => {
    const ticketSeq = ++ticketRequestSeqRef.current;
    attachmentRequestSeqRef.current += 1;
    commentsRequestSeqRef.current += 1;
    auditRequestSeqRef.current += 1;
    currentTicketIdRef.current = undefined;

    setTicket(null);
    setComments([]);
    setCommentsError(null);
    setIsLoadingComments(false);
    setAuditLogs([]);
    setAuditError(null);
    setIsLoadingAudit(false);
    setActiveTab('comments');
    setAttachmentsPage(null);
    setAttachmentPageIndex(0);
    setAttachmentPageSize(DEFAULT_ATTACHMENT_PAGE_SIZE);
    setAttachmentsError(null);
    setIsLoadingAttachments(false);

    if (!id || isNaN(Number(id))) {
      setErrorStatus(404);
      setErrorMessage('Invalid ticket ID');
      setIsLoadingTicket(false);
      return;
    }

    setIsLoadingTicket(true);
    setErrorStatus(null);
    setErrorMessage(null);

    try {
      const data = await getTicketByIdApi(Number(id));
      if (!isMountedRef.current || ticketSeq !== ticketRequestSeqRef.current) {
        return;
      }
      setTicket(data);
    } catch (err: unknown) {
      if (!isMountedRef.current || ticketSeq !== ticketRequestSeqRef.current) {
        return;
      }
      const apiErr = err as { status?: number; message?: string };
      setErrorStatus(apiErr.status || 500);
      setErrorMessage(apiErr.message || 'Failed to load ticket details.');
    } finally {
      if (isMountedRef.current && ticketSeq === ticketRequestSeqRef.current) {
        setIsLoadingTicket(false);
      }
    }
  }, [id]);

  // Fetch comments
  const fetchComments = useCallback(async (ticketId: number) => {
    const seq = ++commentsRequestSeqRef.current;
    setIsLoadingComments(true);
    setCommentsError(null);

    const isStale = () =>
      !isMountedRef.current ||
      seq !== commentsRequestSeqRef.current ||
      currentTicketIdRef.current !== ticketId;

    try {
      const data = await getTicketCommentsApi(ticketId);
      if (isStale()) {
        return;
      }
      setComments(data);
    } catch (err: unknown) {
      if (isStale()) {
        return;
      }
      const apiErr = err as { status?: number; message?: string };
      if (apiErr.status === 404) {
        setCommentsError('Discussion comments could not be found.');
      } else if (apiErr.status === 403) {
        setCommentsError('You do not have permission to view comments for this ticket.');
      } else {
        setCommentsError(apiErr.message || 'Failed to load discussion comments.');
      }
    } finally {
      if (!isStale()) {
        setIsLoadingComments(false);
      }
    }
  }, []);

  // Fetch audit logs
  const fetchAuditLogs = useCallback(async (ticketId: number) => {
    const seq = ++auditRequestSeqRef.current;
    setIsLoadingAudit(true);
    setAuditError(null);

    const isStale = () =>
      !isMountedRef.current ||
      seq !== auditRequestSeqRef.current ||
      currentTicketIdRef.current !== ticketId;

    try {
      const data = await getTicketAuditLogsApi(ticketId);
      if (isStale()) {
        return;
      }
      setAuditLogs(data);
    } catch (err: unknown) {
      if (isStale()) {
        return;
      }
      const apiErr = err as { status?: number; message?: string };
      if (apiErr.status === 404) {
        setAuditError('Audit history could not be found.');
      } else if (apiErr.status === 403) {
        setAuditError('You do not have permission to view audit history for this ticket.');
      } else {
        setAuditError(apiErr.message || 'Failed to load audit trail.');
      }
    } finally {
      if (!isStale()) {
        setIsLoadingAudit(false);
      }
    }
  }, []);

  // Fetch paginated attachments with stale-response protection and empty-last-page recovery
  const fetchAttachments = useCallback(
    async (
      ticketId: number,
      targetPage: number,
      targetSize: number,
      options?: { jumpToLastPage?: boolean }
    ) => {
      const seq = ++attachmentRequestSeqRef.current;
      setIsLoadingAttachments(true);
      setAttachmentsError(null);

      const isStale = () =>
        !isMountedRef.current ||
        seq !== attachmentRequestSeqRef.current ||
        currentTicketIdRef.current !== ticketId;

      try {
        let data = await getTicketAttachmentsApi(ticketId, {
          page: targetPage,
          size: targetSize,
        });
        if (isStale()) {
          return;
        }

        let resolvedPage = targetPage;

        if (options?.jumpToLastPage && data.totalPages > targetPage + 1) {
          const lastPage = data.totalPages - 1;
          data = await getTicketAttachmentsApi(ticketId, {
            page: lastPage,
            size: targetSize,
          });
          if (isStale()) {
            return;
          }
          resolvedPage = lastPage;
        } else if (targetPage > 0 && data.content.length === 0 && data.totalPages > 0) {
          const clampedPage = Math.max(0, data.totalPages - 1);
          data = await getTicketAttachmentsApi(ticketId, {
            page: clampedPage,
            size: targetSize,
          });
          if (isStale()) {
            return;
          }
          resolvedPage = clampedPage;
        }

        setAttachmentPageIndex(resolvedPage);
        setAttachmentPageSize(targetSize);
        setAttachmentsPage(data);
      } catch (err: unknown) {
        if (isStale()) {
          return;
        }
        const apiErr = err as { status?: number; message?: string };
        if (apiErr.status === 404) {
          setAttachmentsError('Ticket or attachments could not be found.');
        } else if (apiErr.status === 403) {
          setAttachmentsError('You do not have permission to view attachments for this ticket.');
        } else {
          setAttachmentsError(apiErr.message || 'Failed to load attachments.');
        }
      } finally {
        if (!isStale()) {
          setIsLoadingAttachments(false);
        }
      }
    },
    []
  );

  useEffect(() => {
    fetchTicket();
  }, [fetchTicket]);

  useEffect(() => {
    const ticketId = ticket?.id;
    currentTicketIdRef.current = ticketId;

    if (ticketId === undefined) {
      return;
    }

    fetchComments(ticketId);
    fetchAuditLogs(ticketId);
    fetchAttachments(ticketId, 0, DEFAULT_ATTACHMENT_PAGE_SIZE);
  }, [ticket?.id, fetchComments, fetchAuditLogs, fetchAttachments]);

  const handleCommentAdded = (newComment: CommentResponse) => {
    setCommentsError(null);
    setComments((prev) => [...prev, newComment]);
  };

  const handleTabKeyDown = (currentTab: ActiveTab, event: KeyboardEvent<HTMLButtonElement>) => {
    const currentIndex = TAB_ORDER.indexOf(currentTab);
    if (currentIndex === -1) {
      return;
    }

    let nextIndex: number | null = null;
    if (event.key === 'ArrowRight') {
      nextIndex = (currentIndex + 1) % TAB_ORDER.length;
    } else if (event.key === 'ArrowLeft') {
      nextIndex = (currentIndex - 1 + TAB_ORDER.length) % TAB_ORDER.length;
    } else if (event.key === 'Home') {
      nextIndex = 0;
    } else if (event.key === 'End') {
      nextIndex = TAB_ORDER.length - 1;
    }

    if (nextIndex !== null) {
      event.preventDefault();
      const nextTab = TAB_ORDER[nextIndex];
      setActiveTab(nextTab);
      tabButtonRefs.current[nextTab]?.focus();
    }
  };

  const handleTicketUpdated = (updated: TicketResponse) => {
    setTicket(updated);
    // Refresh audit history to reflect the transition or assignment
    fetchAuditLogs(updated.id);
  };

  const handleTicketDeleted = () => {
    navigate('/tickets');
  };

  const handleAttachmentPageChange = useCallback(
    (nextPage: number) => {
      const ticketId = currentTicketIdRef.current;
      if (ticketId === undefined) {
        return;
      }
      fetchAttachments(ticketId, nextPage, attachmentPageSize);
    },
    [attachmentPageSize, fetchAttachments]
  );

  const handleAttachmentSizeChange = useCallback(
    (nextSize: number) => {
      const ticketId = currentTicketIdRef.current;
      if (ticketId === undefined) {
        return;
      }
      fetchAttachments(ticketId, 0, nextSize);
    },
    [fetchAttachments]
  );

  const handleAttachmentUploadSuccess = useCallback(async () => {
    const ticketId = currentTicketIdRef.current;
    if (ticketId === undefined) {
      return;
    }
    await Promise.all([
      fetchAttachments(ticketId, attachmentPageIndex, attachmentPageSize, {
        jumpToLastPage: true,
      }),
      fetchAuditLogs(ticketId),
    ]);
  }, [attachmentPageIndex, attachmentPageSize, fetchAttachments, fetchAuditLogs]);

  const handleAttachmentDeleteSuccess = useCallback(async () => {
    const ticketId = currentTicketIdRef.current;
    if (ticketId === undefined) {
      return;
    }
    await Promise.all([
      fetchAttachments(ticketId, attachmentPageIndex, attachmentPageSize),
      fetchAuditLogs(ticketId),
    ]);
  }, [attachmentPageIndex, attachmentPageSize, fetchAttachments, fetchAuditLogs]);

  // Silent 409 conflict sync without toggling isLoadingTicket or unmounting the workspace
  const refreshTicketSilently = useCallback(async () => {
    const ticketId = currentTicketIdRef.current;
    if (ticketId === undefined) {
      return;
    }

    try {
      const updated = await getTicketByIdApi(ticketId);
      if (!isMountedRef.current || currentTicketIdRef.current !== ticketId) {
        return;
      }
      setTicket(updated);
    } catch {
      // Preserve inline conflict feedback without replacing the workspace
    }

    await Promise.all([
      fetchAttachments(ticketId, attachmentPageIndex, attachmentPageSize),
      fetchAuditLogs(ticketId),
    ]);
  }, [attachmentPageIndex, attachmentPageSize, fetchAttachments, fetchAuditLogs]);

  // Determine deletion permissions:
  // Admin can delete any ticket.
  // Agent can delete only if assignedTo === user.userId.
  // Customer cannot delete.
  const canDeleteTicket =
    user?.role === 'ADMIN' ||
    (user?.role === 'AGENT' && ticket?.assignedTo === user?.userId);

  // Determine assign permission: Admin only
  const canAssignTicket = user?.role === 'ADMIN';

  // Determine customer edit permission:
  // Show only when the authenticated user is the ticket owner and their role is CUSTOMER.
  // Hide for CLOSED tickets, non-owners, Agents, and Admins.
  const isCustomerOwner =
    user?.role === 'CUSTOMER' &&
    user?.userId != null &&
    ticket?.createdBy != null &&
    user.userId === ticket.createdBy;

  const canEditTicket = Boolean(isCustomerOwner && ticket?.status !== 'CLOSED');

  return (
    <div className="flex-1 max-w-5xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <Link
          to="/tickets"
          className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 transition-colors mb-3 rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
        >
          <ArrowLeft className="w-3.5 h-3.5" aria-hidden="true" />
          Back to Tickets
        </Link>
      </div>

      {/* Loading Skeleton */}
      {isLoadingTicket && (
        <div className="space-y-4 animate-pulse" aria-label="Loading ticket details">
          <div className="h-10 w-2/3 bg-slate-200 dark:bg-slate-800 rounded-lg" />
          <div className="h-48 w-full bg-slate-200 dark:bg-slate-800 rounded-xl" />
          <div className="h-32 w-full bg-slate-200 dark:bg-slate-800 rounded-xl" />
        </div>
      )}

      {/* Error: 404 Not Found */}
      {!isLoadingTicket && errorStatus === 404 && (
        <div
          role="alert"
          className="p-8 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 text-center max-w-md mx-auto space-y-3 shadow-card"
        >
          <div className="p-3 rounded-full bg-amber-50 dark:bg-amber-950/50 text-amber-600 dark:text-amber-400 inline-flex">
            <HelpCircle className="w-8 h-8" aria-hidden="true" />
          </div>
          <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">Ticket Not Found</h2>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            {errorMessage || `Ticket #${id} could not be found in the system.`}
          </p>
          <div className="pt-1">
            <Link
              to="/tickets"
              className="inline-flex items-center justify-center rounded-lg bg-indigo-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
            >
              Return to Tickets
            </Link>
          </div>
        </div>
      )}

      {/* Error: 403 Forbidden */}
      {!isLoadingTicket && errorStatus === 403 && (
        <div
          role="alert"
          className="p-8 bg-white dark:bg-slate-900 rounded-xl border border-slate-200 dark:border-slate-800 text-center max-w-md mx-auto space-y-3 shadow-card"
        >
          <div className="p-3 rounded-full bg-rose-50 dark:bg-rose-950/50 text-rose-600 dark:text-rose-400 inline-flex">
            <ShieldAlert className="w-8 h-8" aria-hidden="true" />
          </div>
          <h2 className="text-lg font-bold text-slate-900 dark:text-slate-100">Access Denied</h2>
          <p className="text-xs text-slate-600 dark:text-slate-400">
            {errorMessage || `You do not have permission to view ticket #${id}.`}
          </p>
          <div className="pt-1">
            <Link
              to="/tickets"
              className="inline-flex items-center justify-center rounded-lg bg-indigo-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-indigo-700 dark:bg-indigo-500 dark:hover:bg-indigo-600 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 focus-visible:ring-offset-2 dark:focus-visible:ring-offset-slate-900"
            >
              Return to Tickets
            </Link>
          </div>
        </div>
      )}

      {/* Error: Other */}
      {!isLoadingTicket && errorStatus && errorStatus !== 404 && errorStatus !== 403 && (
        <div
          role="alert"
          className="p-6 bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-900/60 rounded-xl text-rose-700 dark:text-rose-300 flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs"
        >
          <div className="flex items-center gap-2">
            <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
            <span>{errorMessage || 'An error occurred while loading this ticket.'}</span>
          </div>
          <Button
            variant="outline"
            size="sm"
            onClick={() => fetchTicket()}
            className="self-start sm:self-auto"
          >
            Retry
          </Button>
        </div>
      )}

      {/* Ticket Workspace View */}
      {!isLoadingTicket && ticket && (
        <div className="space-y-6">
          {/* Header Card */}
          <div className="bg-white dark:bg-slate-900 p-5 sm:p-6 rounded-xl border border-slate-200/80 dark:border-slate-800 shadow-card space-y-4">
            <div className="flex flex-col lg:flex-row lg:items-start lg:justify-between gap-4">
              <div className="space-y-1.5 flex-1 min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-mono text-xs font-semibold text-indigo-700 dark:text-indigo-300 bg-indigo-50 dark:bg-indigo-950/60 border border-indigo-100 dark:border-indigo-900/50 px-2 py-0.5 rounded">
                    #{ticket.id}
                  </span>
                  <StatusBadge status={ticket.status} />
                  <PriorityBadge priority={ticket.priority} />
                  <CategoryBadge category={ticket.category} />
                </div>
                <h1 className="text-xl font-bold text-slate-900 dark:text-slate-100 tracking-tight pt-1 break-words">
                  {ticket.title}
                </h1>
              </div>

              {/* Role-governed Action Buttons */}
              <div className="flex flex-wrap items-center gap-2 self-start">
                {/* Status Progression Control (Agent & Admin) */}
                <StatusTransitionControl
                  ticket={ticket}
                  userRole={user?.role}
                  onStatusUpdated={handleTicketUpdated}
                />

                {/* Customer Ticket Edit Trigger */}
                {canEditTicket && (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setIsEditModalOpen(true)}
                    className="shadow-xs"
                    data-testid="edit-ticket-button"
                    aria-label="Edit Ticket"
                  >
                    <Pencil className="w-3.5 h-3.5 mr-1.5 text-slate-500 dark:text-slate-400" aria-hidden="true" />
                    Edit Ticket
                  </Button>
                )}

                {/* Admin Assignment Trigger */}
                {canAssignTicket && (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setIsAssignModalOpen(true)}
                    className="shadow-xs"
                  >
                    <UserPlus className="w-3.5 h-3.5 mr-1.5 text-slate-500 dark:text-slate-400" aria-hidden="true" />
                    Assign Agent
                  </Button>
                )}

                {/* Authorized Deletion Trigger */}
                {canDeleteTicket && (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setIsDeleteModalOpen(true)}
                    className="text-rose-600 dark:text-rose-400 hover:text-rose-700 dark:hover:text-rose-300 hover:bg-rose-50 dark:hover:bg-rose-950/50 border-rose-200 dark:border-rose-900/60"
                  >
                    <Trash2 className="w-3.5 h-3.5 mr-1.5" aria-hidden="true" />
                    Delete
                  </Button>
                )}
              </div>
            </div>

            {/* Metadata strip */}
            <div className="pt-3 border-t border-slate-100 dark:border-slate-800 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 text-xs text-slate-600 dark:text-slate-400">
              <div className="flex items-center gap-1.5 min-w-0">
                <User className="w-3.5 h-3.5 text-slate-500 dark:text-slate-400 shrink-0" aria-hidden="true" />
                <span className="truncate">
                  Created by:{' '}
                  <strong className="text-slate-800 dark:text-slate-200">
                    {ticket.createdBy === user?.userId ? 'You' : `User #${ticket.createdBy}`}
                  </strong>
                </span>
              </div>

              <div className="flex items-center gap-1.5 min-w-0">
                <UserCheck className="w-3.5 h-3.5 text-slate-500 dark:text-slate-400 shrink-0" aria-hidden="true" />
                <span className="truncate">
                  Assigned to:{' '}
                  <strong className="text-slate-800 dark:text-slate-200">
                    {ticket.assignedTo !== null ? `Agent #${ticket.assignedTo}` : 'Unassigned'}
                  </strong>
                </span>
              </div>

              <div className="flex items-center gap-1.5 min-w-0">
                <Calendar className="w-3.5 h-3.5 text-slate-500 dark:text-slate-400 shrink-0" aria-hidden="true" />
                <span className="truncate">
                  Created:{' '}
                  <strong className="text-slate-800 dark:text-slate-200">
                    {formatSafeDate(ticket.createdAt, 'PP')}
                  </strong>
                </span>
              </div>

              <div className="flex items-center gap-1.5 min-w-0">
                <Clock className="w-3.5 h-3.5 text-slate-500 dark:text-slate-400 shrink-0" aria-hidden="true" />
                <span className="truncate">
                  Updated:{' '}
                  <strong className="text-slate-800 dark:text-slate-200">
                    {formatSafeDate(ticket.updatedAt, 'PPp')}
                  </strong>
                </span>
              </div>
            </div>
          </div>

          {/* Description Card */}
          <Card>
            <CardHeader>
              <CardTitle className="text-base">Ticket Description</CardTitle>
            </CardHeader>
            <CardContent>
              <div className="text-sm text-slate-800 dark:text-slate-200 whitespace-pre-wrap break-words leading-relaxed bg-slate-50/70 dark:bg-slate-950/60 p-4 rounded-lg border border-slate-200/70 dark:border-slate-800">
                {ticket.description}
              </div>
            </CardContent>
          </Card>

          {/* Collaboration, Attachments & History Tabs */}
          <div className="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 shadow-card overflow-hidden">
            {/* Tab navigation headers */}
            <div
              role="tablist"
              aria-label="Ticket workspace sections"
              className="flex border-b border-slate-200 dark:border-slate-800 bg-slate-50/60 dark:bg-slate-950/50 px-4 pt-2 gap-2 overflow-x-auto"
            >
              <button
                ref={(el) => {
                  tabButtonRefs.current.comments = el;
                }}
                id="tab-comments"
                type="button"
                role="tab"
                aria-selected={activeTab === 'comments'}
                aria-controls="panel-comments"
                tabIndex={activeTab === 'comments' ? 0 : -1}
                onClick={() => setActiveTab('comments')}
                onKeyDown={(e) => handleTabKeyDown('comments', e)}
                className={`flex items-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-t-lg transition-colors border-b-2 -mb-[1px] shrink-0 whitespace-nowrap focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 ${
                  activeTab === 'comments'
                    ? 'bg-white dark:bg-slate-900 text-indigo-600 dark:text-indigo-400 border-indigo-600 dark:border-indigo-400 shadow-xs'
                    : 'text-slate-600 dark:text-slate-400 border-transparent hover:text-slate-900 dark:hover:text-slate-200 hover:bg-slate-100/70 dark:hover:bg-slate-800/60'
                }`}
              >
                <MessageSquare className="w-3.5 h-3.5" aria-hidden="true" />
                <span>Discussion</span>
                <span
                  className={`ml-1 px-1.5 py-0.2 rounded-full text-[10px] font-mono ${
                    activeTab === 'comments'
                      ? 'bg-indigo-50 dark:bg-indigo-950/70 text-indigo-700 dark:text-indigo-300 font-bold'
                      : 'bg-slate-200/80 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  {comments.length}
                </span>
              </button>

              <button
                ref={(el) => {
                  tabButtonRefs.current.audit = el;
                }}
                id="tab-audit"
                type="button"
                role="tab"
                aria-selected={activeTab === 'audit'}
                aria-controls="panel-audit"
                tabIndex={activeTab === 'audit' ? 0 : -1}
                onClick={() => setActiveTab('audit')}
                onKeyDown={(e) => handleTabKeyDown('audit', e)}
                className={`flex items-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-t-lg transition-colors border-b-2 -mb-[1px] shrink-0 whitespace-nowrap focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 ${
                  activeTab === 'audit'
                    ? 'bg-white dark:bg-slate-900 text-indigo-600 dark:text-indigo-400 border-indigo-600 dark:border-indigo-400 shadow-xs'
                    : 'text-slate-600 dark:text-slate-400 border-transparent hover:text-slate-900 dark:hover:text-slate-200 hover:bg-slate-100/70 dark:hover:bg-slate-800/60'
                }`}
              >
                <History className="w-3.5 h-3.5" aria-hidden="true" />
                <span>Audit Trail</span>
                <span
                  className={`ml-1 px-1.5 py-0.2 rounded-full text-[10px] font-mono ${
                    activeTab === 'audit'
                      ? 'bg-indigo-50 dark:bg-indigo-950/70 text-indigo-700 dark:text-indigo-300 font-bold'
                      : 'bg-slate-200/80 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  {auditLogs.length}
                </span>
              </button>

              <button
                ref={(el) => {
                  tabButtonRefs.current.attachments = el;
                }}
                id="tab-attachments"
                type="button"
                role="tab"
                aria-selected={activeTab === 'attachments'}
                aria-controls="panel-attachments"
                tabIndex={activeTab === 'attachments' ? 0 : -1}
                onClick={() => setActiveTab('attachments')}
                onKeyDown={(e) => handleTabKeyDown('attachments', e)}
                className={`flex items-center gap-2 px-4 py-2.5 text-xs font-semibold rounded-t-lg transition-colors border-b-2 -mb-[1px] shrink-0 whitespace-nowrap focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 ${
                  activeTab === 'attachments'
                    ? 'bg-white dark:bg-slate-900 text-indigo-600 dark:text-indigo-400 border-indigo-600 dark:border-indigo-400 shadow-xs'
                    : 'text-slate-600 dark:text-slate-400 border-transparent hover:text-slate-900 dark:hover:text-slate-200 hover:bg-slate-100/70 dark:hover:bg-slate-800/60'
                }`}
              >
                <Paperclip className="w-3.5 h-3.5" aria-hidden="true" />
                <span>Attachments</span>
                <span
                  className={`ml-1 px-1.5 py-0.2 rounded-full text-[10px] font-mono ${
                    activeTab === 'attachments'
                      ? 'bg-indigo-50 dark:bg-indigo-950/70 text-indigo-700 dark:text-indigo-300 font-bold'
                      : 'bg-slate-200/80 dark:bg-slate-800 text-slate-700 dark:text-slate-300'
                  }`}
                >
                  {attachmentsPage?.totalElements ?? 0}
                </span>
              </button>
            </div>

            {/* Tab Contents */}
            <div className="p-5 sm:p-6">
              {activeTab === 'comments' ? (
                <div
                  role="tabpanel"
                  id="panel-comments"
                  aria-labelledby="tab-comments"
                  className="space-y-6"
                >
                  {/* Existing Comments */}
                  <CommentTimeline
                    comments={comments}
                    isLoading={isLoadingComments}
                    error={commentsError}
                    onRetry={() => fetchComments(ticket.id)}
                  />

                  {/* New Comment Form */}
                  <div className="pt-4 border-t border-slate-200/80 dark:border-slate-800">
                    <CommentForm
                      ticketId={ticket.id}
                      onCommentAdded={handleCommentAdded}
                    />
                  </div>
                </div>
              ) : activeTab === 'audit' ? (
                <div
                  role="tabpanel"
                  id="panel-audit"
                  aria-labelledby="tab-audit"
                >
                  <AuditTimeline
                    logs={auditLogs}
                    isLoading={isLoadingAudit}
                    error={auditError}
                    onRetry={() => fetchAuditLogs(ticket.id)}
                  />
                </div>
              ) : (
                <div
                  role="tabpanel"
                  id="panel-attachments"
                  aria-labelledby="tab-attachments"
                >
                  <AttachmentsPanel
                    ticketId={ticket.id}
                    ticketStatus={ticket.status}
                    attachmentsPage={attachmentsPage}
                    page={attachmentPageIndex}
                    size={attachmentPageSize}
                    isLoading={isLoadingAttachments}
                    error={attachmentsError}
                    onPageChange={handleAttachmentPageChange}
                    onSizeChange={handleAttachmentSizeChange}
                    onRetry={() =>
                      fetchAttachments(ticket.id, attachmentPageIndex, attachmentPageSize)
                    }
                    onUploadSuccess={handleAttachmentUploadSuccess}
                    onDeleteSuccess={handleAttachmentDeleteSuccess}
                    onConflict={refreshTicketSilently}
                  />
                </div>
              )}
            </div>
          </div>

            {/* Customer Edit Modal */}
            <EditTicketModal
              ticket={ticket}
              isOpen={isEditModalOpen}
              onClose={() => setIsEditModalOpen(false)}
              onUpdated={handleTicketUpdated}
            />

            {/* Admin Assign Modal */}
            <AssignAgentModal
              ticket={ticket}
              isOpen={isAssignModalOpen}
              onClose={() => setIsAssignModalOpen(false)}
              onAssigned={handleTicketUpdated}
            />

            {/* Authorized Deletion Modal */}
            <DeleteTicketModal
              ticket={ticket}
              isOpen={isDeleteModalOpen}
              onClose={() => setIsDeleteModalOpen(false)}
              onDeleted={handleTicketDeleted}
            />
          </div>
        )}
      </div>
  );
}
