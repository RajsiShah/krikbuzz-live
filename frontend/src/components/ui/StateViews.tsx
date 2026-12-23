export function LoadingBlock({ label = 'Loading...' }: { label?: string }) {
  return (
    <div className="space-y-3 py-4" role="status" aria-live="polite" aria-label={label}>
      <div className="h-4 w-2/5 animate-pulse rounded bg-slate-800" />
      <div className="h-10 w-full animate-pulse rounded-lg bg-slate-800/80" />
      <div className="h-10 w-5/6 animate-pulse rounded-lg bg-slate-800/60" />
      <span className="sr-only">{label}</span>
    </div>
  );
}

export function EmptyState({ title, description }: { title: string; description?: string }) {
  return (
    <div className="rounded-xl border border-dashed border-slate-700/80 bg-slate-950/40 px-4 py-8 text-center">
      <p className="text-sm font-medium text-slate-300">{title}</p>
      {description && <p className="mt-1 text-xs text-slate-500">{description}</p>}
    </div>
  );
}

export function ErrorBanner({
  message,
  onRetry,
}: {
  message: string;
  onRetry?: () => void;
}) {
  return (
    <div
      className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-rose-500/30 bg-rose-950/40 px-4 py-3 text-sm text-rose-200"
      role="alert"
    >
      <span>{message}</span>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="rounded-lg border border-rose-400/40 bg-rose-500/10 px-3 py-1 text-xs font-semibold text-rose-100 hover:bg-rose-500/20 focus:outline-none focus:ring-2 focus:ring-rose-400"
        >
          Retry
        </button>
      )}
    </div>
  );
}
