import type { TicketPriority } from '@/types/ticket.types';
import { cn } from '@/lib/utils/cn';

interface PriorityBadgeProps {
  priority: TicketPriority | string;
  className?: string;
}

export function PriorityBadge({ priority, className }: PriorityBadgeProps) {
  const normalized = priority?.toUpperCase();

  const getStyle = () => {
    switch (normalized) {
      case 'URGENT':
        return 'bg-rose-50 dark:bg-rose-950/50 text-rose-700 dark:text-rose-300 border-rose-200/80 dark:border-rose-800/60';
      case 'HIGH':
        return 'bg-orange-50 dark:bg-orange-950/50 text-orange-700 dark:text-orange-300 border-orange-200/80 dark:border-orange-800/60';
      case 'MEDIUM':
        return 'bg-blue-50 dark:bg-blue-950/50 text-blue-700 dark:text-blue-300 border-blue-200/80 dark:border-blue-800/60';
      case 'LOW':
      default:
        return 'bg-slate-100 dark:bg-slate-800 text-slate-700 dark:text-slate-300 border-slate-200 dark:border-slate-700';
    }
  };

  const getLabel = () => {
    return normalized.charAt(0) + normalized.slice(1).toLowerCase();
  };

  return (
    <span
      className={cn(
        'inline-flex items-center px-2 py-0.5 rounded text-xs font-semibold border select-none transition-colors',
        getStyle(),
        className
      )}
    >
      {getLabel()}
    </span>
  );
}
