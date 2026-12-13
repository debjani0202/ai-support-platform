import type { TicketCategory } from '@/types/ticket.types';
import { cn } from '@/lib/utils/cn';

interface CategoryBadgeProps {
  category?: TicketCategory | string | null;
  className?: string;
}

export function CategoryBadge({ category, className }: CategoryBadgeProps) {
  if (!category) {
    return (
      <span
        className={cn(
          'inline-flex items-center px-2 py-0.5 rounded text-xs font-medium bg-slate-100 dark:bg-slate-800 text-slate-500 dark:text-slate-400 italic border border-slate-200 dark:border-slate-700 select-none transition-colors',
          className
        )}
      >
        Uncategorized
      </span>
    );
  }

  const formatCategory = (cat: string) => {
    return cat
      .split('_')
      .map((w) => w.charAt(0) + w.slice(1).toLowerCase())
      .join(' ');
  };

  return (
    <span
      className={cn(
        'inline-flex items-center px-2.5 py-0.5 rounded-md text-xs font-medium bg-indigo-50/70 dark:bg-indigo-950/50 text-indigo-700 dark:text-indigo-300 border border-indigo-100/80 dark:border-indigo-800/60 select-none transition-colors',
        className
      )}
    >
      {formatCategory(category)}
    </span>
  );
}
