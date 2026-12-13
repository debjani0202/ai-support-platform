import type { CommentResponse } from '@/types/comment.types';
import { useAuth } from '@/hooks/useAuth';
import { User, MessageSquare, Clock, AlertCircle, RefreshCw } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { formatSafeRelativeTime } from '@/lib/utils/date';

interface CommentTimelineProps {
  comments: CommentResponse[];
  isLoading: boolean;
  error?: string | null;
  onRetry?: () => void;
}

export function CommentTimeline({
  comments,
  isLoading,
  error,
  onRetry,
}: CommentTimelineProps) {
  const { user } = useAuth();

  if (isLoading) {
    return (
      <div className="space-y-4 animate-pulse" aria-label="Loading comments">
        {Array.from({ length: 3 }).map((_, i) => (
          <div
            key={i}
            className="p-4 rounded-xl bg-slate-100 dark:bg-slate-800/60 border border-slate-200/60 dark:border-slate-700/60 space-y-2"
          >
            <div className="h-4 w-32 bg-slate-200 dark:bg-slate-700 rounded" />
            <div className="h-12 w-full bg-slate-200 dark:bg-slate-700 rounded" />
          </div>
        ))}
      </div>
    );
  }

  if (error) {
    return (
      <div
        role="alert"
        className="p-4 rounded-xl bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 text-rose-700 dark:text-rose-300 flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 text-xs transition-colors"
      >
        <div className="flex items-center gap-2">
          <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
          <span>{error}</span>
        </div>
        {onRetry && (
          <Button type="button" variant="outline" size="sm" onClick={onRetry}>
            <RefreshCw className="w-3.5 h-3.5 mr-1.5" aria-hidden="true" />
            Retry
          </Button>
        )}
      </div>
    );
  }

  if (comments.length === 0) {
    return (
      <div className="p-8 text-center bg-slate-50 dark:bg-slate-800/40 rounded-xl border border-dashed border-slate-200 dark:border-slate-700 text-slate-500 dark:text-slate-400 space-y-2 transition-colors">
        <MessageSquare className="w-8 h-8 mx-auto text-slate-400 dark:text-slate-500 stroke-1" aria-hidden="true" />
        <p className="text-sm font-medium text-slate-700 dark:text-slate-200">No comments yet</p>
        <p className="text-xs text-slate-500 dark:text-slate-400">
          Be the first to add a note or reply to this ticket below.
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {comments.map((comment) => {
        const isAuthor = comment.authorId === user?.userId;

        return (
          <div
            key={comment.id}
            className={`p-4 rounded-xl border transition-colors ${
              isAuthor
                ? 'bg-indigo-50/40 dark:bg-indigo-950/30 border-indigo-100/80 dark:border-indigo-900/50'
                : 'bg-white dark:bg-slate-800/40 border-slate-200/80 dark:border-slate-700/80 shadow-xs'
            }`}
          >
            <div className="flex flex-wrap items-center justify-between gap-2 mb-2">
              <div className="flex flex-wrap items-center gap-2">
                <div
                  className={`p-1.5 rounded-full ${
                    isAuthor
                      ? 'bg-indigo-100 dark:bg-indigo-900/70 text-indigo-700 dark:text-indigo-300'
                      : 'bg-slate-100 dark:bg-slate-700 text-slate-600 dark:text-slate-300'
                  }`}
                >
                  <User className="w-3.5 h-3.5" aria-hidden="true" />
                </div>
                <span className="text-xs font-semibold text-slate-900 dark:text-slate-100">
                  {comment.authorName}
                </span>
                {isAuthor && (
                  <span className="px-1.5 py-0.2 rounded text-[10px] font-semibold bg-indigo-100 dark:bg-indigo-900/70 text-indigo-700 dark:text-indigo-300 border border-indigo-200/60 dark:border-indigo-800/60">
                    You
                  </span>
                )}
                <span className="text-[11px] font-mono text-slate-500 dark:text-slate-400">
                  (User #{comment.authorId})
                </span>
              </div>

              <div className="flex items-center gap-1 text-[11px] text-slate-500 dark:text-slate-400">
                <Clock className="w-3 h-3" aria-hidden="true" />
                <span>{formatSafeRelativeTime(comment.createdAt)}</span>
              </div>
            </div>

            <p className="text-sm text-slate-800 dark:text-slate-200 whitespace-pre-wrap leading-relaxed sm:pl-7">
              {comment.content}
            </p>
          </div>
        );
      })}
    </div>
  );
}
