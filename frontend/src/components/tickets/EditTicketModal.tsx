import { useState, useEffect } from 'react';
import * as Dialog from '@radix-ui/react-dialog';
import type { TicketResponse, UpdateTicketRequest } from '@/types/ticket.types';
import { updateTicketApi } from '@/lib/api/tickets';
import { Button } from '@/components/ui/Button';
import { Pencil, X, AlertCircle } from 'lucide-react';
import { toast } from 'sonner';

interface EditTicketModalProps {
  ticket: TicketResponse;
  isOpen: boolean;
  onClose: () => void;
  onUpdated: (updatedTicket: TicketResponse) => void;
}

interface FieldErrors {
  title?: string;
  description?: string;
}

export function EditTicketModal({
  ticket,
  isOpen,
  onClose,
  onUpdated,
}: EditTicketModalProps) {
  const [title, setTitle] = useState(ticket.title);
  const [description, setDescription] = useState(ticket.description);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  useEffect(() => {
    if (isOpen) {
      setTitle(ticket.title);
      setDescription(ticket.description);
      setFieldErrors({});
      setSubmitError(null);
      setIsSubmitting(false);
    }
  }, [isOpen, ticket]);

  // Strict UI guard: customers cannot edit closed tickets
  if (ticket.status === 'CLOSED') {
    return null;
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isSubmitting) return;

    const trimmedTitle = title.trim();
    const trimmedDescription = description.trim();
    const errors: FieldErrors = {};

    if (!trimmedTitle) {
      errors.title = 'Title is required';
    } else if (trimmedTitle.length > 255) {
      errors.title = 'Title must not exceed 255 characters';
    }

    if (!trimmedDescription) {
      errors.description = 'Description is required';
    } else if (trimmedDescription.length > 10000) {
      errors.description = 'Description must not exceed 10000 characters';
    }

    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors);
      return;
    }

    setFieldErrors({});
    setSubmitError(null);
    setIsSubmitting(true);

    const payload: UpdateTicketRequest = {
      title: trimmedTitle,
      description: trimmedDescription,
      status: ticket.status,
      priority: ticket.priority,
      category: ticket.category ?? undefined,
    };

    try {
      const updatedTicket = await updateTicketApi(ticket.id, payload);
      toast.success(`Ticket #${ticket.id} updated successfully.`);
      onUpdated(updatedTicket);
      onClose();
    } catch (err: unknown) {
      const apiErr = err as { message?: string; status?: number };
      if (apiErr.status === 403) {
        setSubmitError(apiErr.message || 'You are not authorized to edit this ticket.');
      } else if (apiErr.status === 400) {
        setSubmitError(apiErr.message || 'Invalid ticket update request.');
      } else {
        setSubmitError(apiErr.message || 'An error occurred while updating the ticket.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog.Root open={isOpen} onOpenChange={(open) => !open && onClose()}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 bg-slate-950/50 backdrop-blur-xs z-50 animate-in fade-in duration-200" />
        <Dialog.Content className="fixed left-[50%] top-[50%] z-50 w-[calc(100%-2rem)] max-w-lg max-h-[90vh] overflow-y-auto translate-x-[-50%] translate-y-[-50%] rounded-xl bg-white dark:bg-slate-900 p-6 shadow-xl border border-slate-200 dark:border-slate-800 animate-in zoom-in-95 duration-200 focus:outline-none">
          <div className="flex items-start justify-between mb-4">
            <div className="flex items-center gap-2">
              <div className="p-2 rounded-lg bg-indigo-50 dark:bg-indigo-950/60 text-indigo-600 dark:text-indigo-400">
                <Pencil className="w-5 h-5" aria-hidden="true" />
              </div>
              <div>
                <Dialog.Title className="text-base font-bold text-slate-900 dark:text-slate-100">
                  Edit Ticket #{ticket.id}
                </Dialog.Title>
                <Dialog.Description className="text-xs text-slate-500 dark:text-slate-400">
                  Update the title and description for this ticket.
                </Dialog.Description>
              </div>
            </div>

            <Dialog.Close asChild>
              <button
                type="button"
                className="text-slate-400 hover:text-slate-600 dark:text-slate-500 dark:hover:text-slate-300 p-1 rounded-md transition-colors focus:outline-none focus-visible:ring-2 focus-visible:ring-indigo-500 cursor-pointer"
                aria-label="Close"
              >
                <X className="w-4 h-4" aria-hidden="true" />
              </button>
            </Dialog.Close>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4">
            {submitError && (
              <div
                className="p-3 rounded-lg bg-rose-50 dark:bg-rose-950/40 border border-rose-200 dark:border-rose-800/70 text-rose-700 dark:text-rose-300 text-xs flex items-center gap-2"
                role="alert"
              >
                <AlertCircle className="w-4 h-4 shrink-0" aria-hidden="true" />
                <span>{submitError}</span>
              </div>
            )}

            {/* Title field */}
            <div>
              <label htmlFor="edit-ticket-title" className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                Title <span className="text-rose-500">*</span>
              </label>
              <input
                id="edit-ticket-title"
                type="text"
                value={title}
                onChange={(e) => {
                  setTitle(e.target.value);
                  if (fieldErrors.title) {
                    setFieldErrors((prev) => ({ ...prev, title: undefined }));
                  }
                }}
                maxLength={255}
                disabled={isSubmitting}
                placeholder="Brief summary of the issue"
                className={`w-full px-3 py-2 text-sm rounded-lg border bg-white dark:bg-slate-950/60 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 ${
                  fieldErrors.title
                    ? 'border-rose-300 dark:border-rose-700 focus:ring-rose-500'
                    : 'border-slate-300 dark:border-slate-700 focus:ring-indigo-500'
                } focus:outline-none focus:ring-2 transition-colors`}
              />
              {fieldErrors.title && (
                <p className="mt-1 text-xs text-rose-600 dark:text-rose-400" data-testid="title-error">
                  {fieldErrors.title}
                </p>
              )}
            </div>

            {/* Description field */}
            <div>
              <label htmlFor="edit-ticket-description" className="block text-xs font-semibold text-slate-700 dark:text-slate-300 mb-1">
                Description <span className="text-rose-500">*</span>
              </label>
              <textarea
                id="edit-ticket-description"
                rows={5}
                value={description}
                onChange={(e) => {
                  setDescription(e.target.value);
                  if (fieldErrors.description) {
                    setFieldErrors((prev) => ({ ...prev, description: undefined }));
                  }
                }}
                maxLength={10000}
                disabled={isSubmitting}
                placeholder="Detailed description of the issue"
                className={`w-full px-3 py-2 text-sm rounded-lg border bg-white dark:bg-slate-950/60 text-slate-900 dark:text-slate-100 placeholder:text-slate-400 dark:placeholder:text-slate-500 ${
                  fieldErrors.description
                    ? 'border-rose-300 dark:border-rose-700 focus:ring-rose-500'
                    : 'border-slate-300 dark:border-slate-700 focus:ring-indigo-500'
                } focus:outline-none focus:ring-2 transition-colors`}
              />
              {fieldErrors.description && (
                <p className="mt-1 text-xs text-rose-600 dark:text-rose-400" data-testid="description-error">
                  {fieldErrors.description}
                </p>
              )}
            </div>

            <div className="flex justify-end gap-2 pt-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                onClick={onClose}
                disabled={isSubmitting}
              >
                Cancel
              </Button>
              <Button
                type="submit"
                variant="primary"
                size="sm"
                isLoading={isSubmitting}
                disabled={isSubmitting}
              >
                Save Changes
              </Button>
            </div>
          </form>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
