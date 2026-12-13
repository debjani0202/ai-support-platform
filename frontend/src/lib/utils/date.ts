import { format, formatDistanceToNow, parseISO } from 'date-fns';

export const DATE_FALLBACK_TEXT = 'Date unavailable';

/**
 * Formats an ISO timestamp string using date-fns `format`.
 * Returns a consistent fallback ("Date unavailable") for missing or malformed timestamps.
 */
export function formatSafeDate(
  dateStr?: string | null,
  pattern: string = 'PPp',
  fallback: string = DATE_FALLBACK_TEXT
): string {
  if (!dateStr || typeof dateStr !== 'string') {
    return fallback;
  }
  try {
    const parsed = parseISO(dateStr);
    if (Number.isNaN(parsed.getTime())) {
      return fallback;
    }
    return format(parsed, pattern);
  } catch {
    return fallback;
  }
}

/**
 * Formats an ISO timestamp string as a relative distance string (e.g., "2 hours ago").
 * Returns a consistent fallback ("Date unavailable") for missing or malformed timestamps.
 */
export function formatSafeRelativeTime(
  dateStr?: string | null,
  fallback: string = DATE_FALLBACK_TEXT
): string {
  if (!dateStr || typeof dateStr !== 'string') {
    return fallback;
  }
  try {
    const parsed = parseISO(dateStr);
    if (Number.isNaN(parsed.getTime())) {
      return fallback;
    }
    return formatDistanceToNow(parsed, { addSuffix: true });
  } catch {
    return fallback;
  }
}
