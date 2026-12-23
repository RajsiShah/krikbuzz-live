interface VoiceMicButtonProps {
  isListening: boolean;
  disabled?: boolean;
  onClick: () => void;
  size?: 'sm' | 'md';
}

export function VoiceMicButton({
  isListening,
  disabled = false,
  onClick,
  size = 'sm',
}: VoiceMicButtonProps) {
  const paddingClass = size === 'sm' ? 'px-2.5 py-2' : 'px-3 py-2';

  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      aria-label={isListening ? 'Stop voice input' : 'Ask by voice'}
      aria-pressed={isListening}
      title={isListening ? 'Listening... click to stop' : 'Ask by voice'}
      className={`shrink-0 rounded-lg border transition focus:outline-none focus:ring-2 focus:ring-emerald-400 disabled:opacity-50 ${paddingClass} ${
        isListening
          ? 'animate-pulse border-rose-400 bg-rose-500/20 text-rose-300'
          : 'border-slate-700 bg-slate-950 text-slate-300 hover:border-emerald-400 hover:text-emerald-300'
      }`}
    >
      <svg
        xmlns="http://www.w3.org/2000/svg"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
        className="h-4 w-4"
        aria-hidden="true"
      >
        <path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z" />
        <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
        <line x1="12" x2="12" y1="19" y2="22" />
      </svg>
    </button>
  );
}
