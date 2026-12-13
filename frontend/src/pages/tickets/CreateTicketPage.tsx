import { useState, useEffect, useRef } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useNavigate, Link } from 'react-router-dom';
import { createTicketSchema, type CreateTicketFormValues } from '@/lib/validation/ticket.schema';
import { createTicketApi } from '@/lib/api/tickets';
import { classifyTicketApi, suggestPriorityApi } from '@/lib/api/ai';
import type { TicketCategory, TicketPriority } from '@/types/ticket.types';
import { Card, CardHeader, CardTitle, CardDescription, CardContent } from '@/components/ui/Card';
import { Input } from '@/components/ui/Input';
import { Button } from '@/components/ui/Button';
import { CategoryBadge } from '@/components/badges/CategoryBadge';
import { PriorityBadge } from '@/components/badges/PriorityBadge';
import { Sparkles, AlertCircle, ArrowLeft } from 'lucide-react';
import { toast } from 'sonner';

export function CreateTicketPage() {
  const navigate = useNavigate();
  const [generalError, setGeneralError] = useState<string | null>(null);

  // Category classification preview state
  const [isSuggesting, setIsSuggesting] = useState<boolean>(false);
  const [suggestedCategory, setSuggestedCategory] = useState<TicketCategory | null>(null);
  const [suggestionNotice, setSuggestionNotice] = useState<string | null>(null);
  const [suggestionError, setSuggestionError] = useState<string | null>(null);

  // Priority suggestion state
  const [isSuggestingPriority, setIsSuggestingPriority] = useState<boolean>(false);
  const [suggestedPriority, setSuggestedPriority] = useState<TicketPriority | null>(null);
  const [priorityNotice, setPriorityNotice] = useState<string | null>(null);
  const [priorityError, setPriorityError] = useState<string | null>(null);

  // In-flight request guards and sequence tracking for category
  const isSuggestingRef = useRef<boolean>(false);
  const requestSeqRef = useRef<number>(0);

  // In-flight request guards and sequence tracking for priority
  const isSuggestingPriorityRef = useRef<boolean>(false);
  const priorityRequestSeqRef = useRef<number>(0);

  const {
    register,
    handleSubmit,
    setError,
    setValue,
    getValues,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<CreateTicketFormValues>({
    resolver: zodResolver(createTicketSchema),
    defaultValues: {
      title: '',
      description: '',
      priority: 'MEDIUM',
      category: null,
    },
  });

  const selectedCategory = watch('category');
  const watchTitle = watch('title');
  const watchDescription = watch('description');

  const isPriorityInputValid = Boolean(
    watchTitle?.trim() &&
    watchDescription?.trim() &&
    watchTitle.trim().length <= 255
  );

  // Whenever title or description changes:
  // Invalidate any active in-flight requests, reset loading states, and clear previous suggestions, notices, and errors
  useEffect(() => {
    // Invalidate category
    requestSeqRef.current += 1;
    isSuggestingRef.current = false;
    setIsSuggesting(false);
    setSuggestedCategory(null);
    setSuggestionNotice(null);
    setSuggestionError(null);

    // Invalidate priority
    priorityRequestSeqRef.current += 1;
    isSuggestingPriorityRef.current = false;
    setIsSuggestingPriority(false);
    setSuggestedPriority(null);
    setPriorityNotice(null);
    setPriorityError(null);
  }, [watchTitle, watchDescription]);

  // Clean up in-flight requests on component unmount
  useEffect(() => {
    return () => {
      requestSeqRef.current += 1;
      isSuggestingRef.current = false;

      priorityRequestSeqRef.current += 1;
      isSuggestingPriorityRef.current = false;
    };
  }, []);

  // Request category classification with synchronous ref guard and request version verification
  const handleSuggestCategory = async () => {
    if (isSuggestingRef.current || isSuggesting) {
      return;
    }

    const title = getValues('title')?.trim();
    const description = getValues('description')?.trim();

    setSuggestionError(null);
    setSuggestionNotice(null);

    if (!title || !description) {
      setSuggestionError('Please provide both a title and description before requesting a category suggestion.');
      return;
    }

    // Set synchronous guard immediately before calling API and track request sequence
    isSuggestingRef.current = true;
    setIsSuggesting(true);
    const currentRequestId = ++requestSeqRef.current;

    try {
      const data = await classifyTicketApi({ title, description });

      // If the request was invalidated while in flight, discard the response
      if (currentRequestId !== requestSeqRef.current) {
        return;
      }

      if (data.category) {
        setSuggestedCategory(data.category);
        setSuggestionNotice(null);
      } else {
        setSuggestedCategory(null);
        setSuggestionNotice('AI could not determine a specific category. You may choose one manually or leave auto-classify enabled.');
      }
    } catch (err: unknown) {
      // Discard error if request is stale
      if (currentRequestId !== requestSeqRef.current) {
        return;
      }

      const apiErr = err as { message?: string };
      setSuggestedCategory(null);
      setSuggestionError(apiErr.message || 'Unable to fetch category suggestion. You may select a category manually.');
    } finally {
      // Only reset the loading state if this request is still the active one
      if (currentRequestId === requestSeqRef.current) {
        isSuggestingRef.current = false;
        setIsSuggesting(false);
      }
    }
  };

  const handleApplySuggestion = () => {
    if (suggestedCategory) {
      setValue('category', suggestedCategory, { shouldValidate: true, shouldDirty: true });
      toast.info(`Applied suggested category: ${suggestedCategory.replace('_', ' ')}`);
    }
  };

  // Request priority suggestion with synchronous ref guard and request sequence verification
  const handleSuggestPriority = async () => {
    if (isSuggestingPriorityRef.current || isSuggestingPriority) {
      return;
    }

    const title = getValues('title')?.trim();
    const description = getValues('description')?.trim();

    setPriorityError(null);
    setPriorityNotice(null);

    if (!title || !description) {
      setPriorityError('Please provide both a title and description before requesting a priority suggestion.');
      return;
    }

    if (title.length > 255) {
      setPriorityError('Title must not exceed 255 characters.');
      return;
    }

    isSuggestingPriorityRef.current = true;
    setIsSuggestingPriority(true);
    const currentRequestId = ++priorityRequestSeqRef.current;

    try {
      const data = await suggestPriorityApi({ title, description });

      if (currentRequestId !== priorityRequestSeqRef.current) {
        return;
      }

      if (data.priority) {
        setSuggestedPriority(data.priority);
        setPriorityNotice(null);
      } else {
        setSuggestedPriority(null);
        setPriorityNotice("We couldn't determine a reliable priority. Please choose one manually.");
      }
    } catch (err: unknown) {
      if (currentRequestId !== priorityRequestSeqRef.current) {
        return;
      }

      const apiErr = err as { message?: string };
      setSuggestedPriority(null);
      setPriorityError(apiErr.message || 'Unable to fetch priority suggestion. Please choose a priority manually.');
    } finally {
      if (currentRequestId === priorityRequestSeqRef.current) {
        isSuggestingPriorityRef.current = false;
        setIsSuggestingPriority(false);
      }
    }
  };

  const handleApplyPrioritySuggestion = () => {
    if (suggestedPriority) {
      setValue('priority', suggestedPriority, { shouldValidate: true, shouldDirty: true });
      const formattedPriority = suggestedPriority.charAt(0) + suggestedPriority.slice(1).toLowerCase();
      toast.info(`Priority updated to ${formattedPriority}`);
    }
  };

  const onSubmit = async (values: CreateTicketFormValues) => {
    setGeneralError(null);
    try {
      // If category is null or empty, backend AI classifier will categorize it
      const response = await createTicketApi({
        title: values.title.trim(),
        description: values.description.trim(),
        priority: values.priority,
        category: values.category || null,
      });

      toast.success(
        `Ticket #${response.id} created successfully! Categorized as ${response.category}.`
      );
      navigate(`/tickets/${response.id}`);
    } catch (err: unknown) {
      const apiErr = err as {
        message?: string;
        errors?: Record<string, string>;
      };

      if (apiErr.errors) {
        Object.entries(apiErr.errors).forEach(([field, msg]) => {
          if (field === 'title' || field === 'description' || field === 'priority') {
            setError(field, { message: msg });
          }
        });
      }

      if (apiErr.message) {
        setGeneralError(apiErr.message);
      } else {
        setGeneralError('Failed to create ticket. Please check your input and try again.');
      }
    }
  };

  return (
    <div className="flex-1 max-w-3xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <div>
        <Link
          to="/tickets"
          className="inline-flex items-center gap-1.5 text-xs text-slate-600 dark:text-slate-400 hover:text-slate-900 dark:hover:text-slate-100 transition-colors mb-3 rounded focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500"
        >
          <ArrowLeft className="w-3.5 h-3.5" aria-hidden="true" />
          Back to Tickets
        </Link>
        <h1 className="text-2xl font-bold text-slate-900 dark:text-slate-100 tracking-tight">
          Submit New Support Ticket
        </h1>
        <p className="text-xs text-slate-500 dark:text-slate-400 mt-1">
          Describe your issue. Our AI classification pipeline will triage and tag your ticket.
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>Ticket Details</CardTitle>
          <CardDescription>
            Provide clear and detailed information to help our support team resolve your issue quickly.
          </CardDescription>
        </CardHeader>

        <CardContent>
          <form onSubmit={handleSubmit(onSubmit)} className="space-y-5" noValidate>
            {generalError && (
              <div
                role="alert"
                className="rounded-lg bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 p-3.5 flex items-start gap-2.5 text-rose-700 dark:text-rose-300 text-xs"
              >
                <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                <span>{generalError}</span>
              </div>
            )}

            {/* Title input */}
            <Input
              label="Ticket Title"
              placeholder="e.g. Cannot process credit card invoice payment"
              {...register('title')}
              error={errors.title?.message}
              helperText="Brief summary of the issue (max 255 characters)"
            />

            {/* Priority Select */}
            <div className="space-y-1.5 text-left">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <label
                  htmlFor="priority"
                  className="block text-xs font-semibold uppercase tracking-wider text-slate-700 dark:text-slate-300"
                >
                  Priority Level
                </label>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={handleSuggestPriority}
                  isLoading={isSuggestingPriority}
                  disabled={isSuggestingPriority || !isPriorityInputValid}
                  className="text-xs h-7 px-2.5 gap-1.5 text-indigo-600 dark:text-indigo-400 border-indigo-200 dark:border-indigo-800/70 hover:bg-indigo-50 dark:hover:bg-indigo-950/50"
                >
                  {!isSuggestingPriority && (
                    <Sparkles className="w-3.5 h-3.5 text-indigo-600 dark:text-indigo-400" aria-hidden="true" />
                  )}
                  {isSuggestingPriority ? 'Analysing ticket...' : 'Suggest priority'}
                </Button>
              </div>
              <select
                id="priority"
                {...register('priority')}
                className="flex h-10 w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm text-slate-900 dark:text-slate-100 focus:border-indigo-500 dark:focus:border-indigo-400 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 transition-colors shadow-xs"
              >
                <option value="LOW">Low (General inquiry, cosmetic issue)</option>
                <option value="MEDIUM">Medium (Normal business impact)</option>
                <option value="HIGH">High (Major function impaired)</option>
                <option value="URGENT">Urgent (Critical system block, billing down)</option>
              </select>
              {errors.priority && (
                <p className="text-xs text-rose-600 dark:text-rose-400 font-medium">
                  {errors.priority.message}
                </p>
              )}

              {/* Inline priority suggestion error banner */}
              {priorityError && (
                <div
                  role="alert"
                  className="rounded-lg bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 p-2.5 flex items-start gap-2 text-rose-700 dark:text-rose-300 text-xs mt-1.5"
                >
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{priorityError}</span>
                </div>
              )}

              {/* Inline priority suggestion notice banner (when priority is null) */}
              {priorityNotice && (
                <div className="rounded-lg bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800/70 p-2.5 flex items-start gap-2 text-amber-800 dark:text-amber-300 text-xs mt-1.5">
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{priorityNotice}</span>
                </div>
              )}

              {/* AI Priority Suggestion preview callout */}
              {suggestedPriority && (
                <div className="p-3 rounded-lg bg-indigo-50 dark:bg-indigo-950/40 border border-indigo-200 dark:border-indigo-800/70 flex flex-wrap items-center justify-between gap-3 mt-2">
                  <div className="flex items-center gap-2.5 text-xs text-indigo-950 dark:text-indigo-100">
                    <span className="font-semibold text-[10px] tracking-wider uppercase px-1.5 py-0.5 rounded bg-indigo-100 dark:bg-indigo-900/70 text-indigo-700 dark:text-indigo-300 border border-indigo-200 dark:border-indigo-800">
                      AI SUGGESTION
                    </span>
                    <span>
                      Suggested priority:{' '}
                      <PriorityBadge priority={suggestedPriority} />
                    </span>
                  </div>
                  <Button
                    type="button"
                    size="sm"
                    variant="primary"
                    onClick={handleApplyPrioritySuggestion}
                    className="text-xs h-7 px-2.5"
                  >
                    Apply suggestion
                  </Button>
                </div>
              )}
            </div>

            {/* Category Select (with AI auto-classify option) */}
            <div className="space-y-1.5 text-left">
              <div className="flex items-center justify-between gap-2 flex-wrap">
                <label
                  htmlFor="category"
                  className="block text-xs font-semibold uppercase tracking-wider text-slate-700 dark:text-slate-300"
                >
                  Category (Optional)
                </label>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={handleSuggestCategory}
                  isLoading={isSuggesting}
                  disabled={isSuggesting}
                  className="text-xs h-7 px-2.5 gap-1.5 text-indigo-600 dark:text-indigo-400 border-indigo-200 dark:border-indigo-800/70 hover:bg-indigo-50 dark:hover:bg-indigo-950/50"
                >
                  {!isSuggesting && (
                    <Sparkles className="w-3.5 h-3.5 text-indigo-600 dark:text-indigo-400" aria-hidden="true" />
                  )}
                  {isSuggesting ? 'Analysing ticket...' : 'Suggest Category'}
                </Button>
              </div>

              <select
                id="category"
                {...register('category')}
                className="flex h-10 w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm text-slate-900 dark:text-slate-100 focus:border-indigo-500 dark:focus:border-indigo-400 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 transition-colors shadow-xs"
              >
                <option value="">⚡ Auto-classify using AI (Recommended)</option>
                <option value="ACCOUNT_ACCESS">Account Access</option>
                <option value="PAYMENT">Payment & Invoicing</option>
                <option value="TECHNICAL_ISSUE">Technical Issue</option>
                <option value="BUG_REPORT">Bug Report</option>
                <option value="FEATURE_REQUEST">Feature Request</option>
                <option value="GENERAL_QUERY">General Query</option>
              </select>

              {/* Inline suggestion error banner */}
              {suggestionError && (
                <div
                  role="alert"
                  className="rounded-lg bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 p-2.5 flex items-start gap-2 text-rose-700 dark:text-rose-300 text-xs mt-1.5"
                >
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{suggestionError}</span>
                </div>
              )}

              {/* Inline suggestion notice banner (e.g. AI could not determine a category) */}
              {suggestionNotice && (
                <div className="rounded-lg bg-amber-50 dark:bg-amber-950/40 border border-amber-200 dark:border-amber-800/70 p-2.5 flex items-start gap-2 text-amber-800 dark:text-amber-300 text-xs mt-1.5">
                  <AlertCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>{suggestionNotice}</span>
                </div>
              )}

              {/* AI Suggestion preview callout */}
              {suggestedCategory && (
                <div className="p-3 rounded-lg bg-indigo-50 dark:bg-indigo-950/40 border border-indigo-200 dark:border-indigo-800/70 flex flex-wrap items-center justify-between gap-3 mt-2">
                  <div className="flex items-center gap-2 text-xs text-indigo-900 dark:text-indigo-100">
                    <Sparkles className="w-4 h-4 text-indigo-600 dark:text-indigo-400 shrink-0" aria-hidden="true" />
                    <span>
                      Suggested: <CategoryBadge category={suggestedCategory} />
                    </span>
                  </div>
                  <Button
                    type="button"
                    size="sm"
                    variant="primary"
                    onClick={handleApplySuggestion}
                    className="text-xs h-7 px-2.5"
                  >
                    Apply Suggestion
                  </Button>
                </div>
              )}

              {/* AI banner shown when category is empty/auto and no suggestion active */}
              {!selectedCategory && !suggestedCategory && !suggestionNotice && (
                <div className="p-3 rounded-lg bg-indigo-50/70 dark:bg-indigo-950/40 border border-indigo-100 dark:border-indigo-800/60 flex items-start gap-2.5 text-indigo-800 dark:text-indigo-200 text-xs mt-2">
                  <Sparkles className="w-4 h-4 text-indigo-600 dark:text-indigo-400 shrink-0 mt-0.5" aria-hidden="true" />
                  <span>
                    <strong>AI Auto-Classification Enabled:</strong> Leaving category empty sends a null value.
                    The backend will automatically analyze your title and description using regex rules and local Ollama (<code>qwen3:4b</code>).
                  </span>
                </div>
              )}
            </div>

            {/* Description textarea */}
            <div className="space-y-1.5 text-left">
              <label
                htmlFor="description"
                className="block text-xs font-semibold uppercase tracking-wider text-slate-700 dark:text-slate-300"
              >
                Detailed Description
              </label>
              <textarea
                id="description"
                rows={6}
                placeholder="Provide complete steps to reproduce the issue, error codes, and what you expected to happen..."
                {...register('description')}
                className="flex w-full rounded-lg border border-slate-300 dark:border-slate-700 bg-white dark:bg-slate-900 px-3 py-2 text-sm text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 focus:border-indigo-500 dark:focus:border-indigo-400 focus:outline-none focus:ring-2 focus:ring-indigo-500/20 dark:focus:ring-indigo-400/20 transition-colors shadow-xs"
              />
              {errors.description && (
                <p className="text-xs text-rose-600 dark:text-rose-400 font-medium">
                  {errors.description.message}
                </p>
              )}
            </div>

            {/* Action Buttons */}
            <div className="flex items-center justify-end gap-3 pt-3 border-t border-slate-100 dark:border-slate-800">
              <Link to="/tickets">
                <Button type="button" variant="outline">
                  Cancel
                </Button>
              </Link>
              <Button type="submit" variant="primary" isLoading={isSubmitting}>
                Create Ticket
              </Button>
            </div>
          </form>
        </CardContent>
      </Card>
      </div>
  );
}
