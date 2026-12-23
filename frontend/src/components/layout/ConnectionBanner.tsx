import type { WsConnectionState } from '../../types/ws';

interface ConnectionBannerProps {
  state: WsConnectionState;
  lastSeq: number;
  onReconnect: () => void;
}

const STATE_CONFIG: Record<
  WsConnectionState,
  { label: string; dot: string; classes: string }
> = {
  live: {
    label: 'LIVE',
    dot: 'bg-emerald-400 animate-pulse',
    classes: 'border-emerald-500/30 bg-emerald-500/10 text-emerald-300',
  },
  replaying: {
    label: 'Syncing missed balls...',
    dot: 'bg-amber-400 animate-pulse',
    classes: 'border-amber-500/30 bg-amber-500/10 text-amber-200',
  },
  connecting: {
    label: 'Connecting...',
    dot: 'bg-amber-400',
    classes: 'border-amber-500/30 bg-amber-500/10 text-amber-200',
  },
  reconnecting: {
    label: 'Reconnecting...',
    dot: 'bg-amber-400 animate-pulse',
    classes: 'border-amber-500/30 bg-amber-500/10 text-amber-200',
  },
  disconnected: {
    label: 'Disconnected',
    dot: 'bg-rose-400',
    classes: 'border-rose-500/30 bg-rose-500/10 text-rose-200',
  },
};

export function ConnectionBanner({ state, lastSeq, onReconnect }: ConnectionBannerProps) {
  const cfg = STATE_CONFIG[state];

  return (
    <div
      className={`flex flex-wrap items-center justify-between gap-2 rounded-xl border px-3.5 py-2 text-xs font-medium ${cfg.classes}`}
      role="status"
      aria-live="polite"
    >
      <div className="flex items-center gap-2">
        <span className={`inline-block h-2 w-2 rounded-full ${cfg.dot}`} aria-hidden="true" />
        <span className="font-semibold tracking-wide">{cfg.label}</span>
        <span className="opacity-70">• seq #{lastSeq}</span>
      </div>
      {(state === 'disconnected' || state === 'reconnecting') && (
        <button
          type="button"
          onClick={onReconnect}
          className="rounded-md border border-current/30 px-2.5 py-1 text-[11px] font-semibold hover:bg-white/10 focus:outline-none focus:ring-2 focus:ring-current"
        >
          Reconnect
        </button>
      )}
    </div>
  );
}
