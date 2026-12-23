import { useState, type FormEvent } from 'react';
import axios from 'axios';
import { Link } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { sendChatMessage } from '../../services/chatService';
import type { ChatMessageDto } from '../../types/chat';
import { EmptyState, ErrorBanner } from '../ui/StateViews';

interface FanChatPanelProps {
  matchId: string;
  messages: ChatMessageDto[];
  onMessageSent: (msg: ChatMessageDto) => void;
}

export function FanChatPanel({ matchId, messages, onMessageSent }: FanChatPanelProps) {
  const { isAuthenticated } = useAuth();
  const [text, setText] = useState('');
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    const trimmed = text.trim();
    if (!trimmed || sending) return;

    setError(null);
    setSending(true);
    try {
      const saved = await sendChatMessage(matchId, { text: trimmed });
      onMessageSent(saved);
      setText('');
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        const status = err.response?.status;
        if (status === 422) {
          setError(message || 'Message blocked by moderation policy.');
        } else if (status === 429) {
          setError(message || 'Rate limit reached (5 messages / 10s). Wait a moment.');
        } else if (status === 503) {
          setError(message || 'Chat moderation is temporarily unavailable.');
        } else {
          setError(message || 'Could not send message.');
        }
      } else {
        setError('Could not send message.');
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <div className="flex flex-col gap-3">
      <div className="max-h-72 min-h-[200px] space-y-2 overflow-y-auto pr-1" aria-label="Fan chat messages">
        {messages.length === 0 ? (
          <EmptyState title="No messages yet" description="Say hello and cheer for your team!" />
        ) : (
          messages.map((m) => (
            <div key={m.id} className="rounded-lg border border-slate-800/80 bg-slate-950/60 px-3 py-2 text-xs">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-emerald-300">{m.userName}</span>
                <span className="text-[10px] text-slate-500">
                  {new Date(m.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                </span>
              </div>
              <p className="mt-0.5 text-slate-200">{m.text}</p>
            </div>
          ))
        )}
      </div>

      {error && <ErrorBanner message={error} />}

      {isAuthenticated ? (
        <form onSubmit={handleSubmit} className="flex gap-2">
          <input
            type="text"
            aria-label="Chat message"
            maxLength={300}
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="What a shot!"
            className="min-w-0 flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-slate-100 focus:border-emerald-400 focus:outline-none focus:ring-1 focus:ring-emerald-400"
          />
          <button
            type="submit"
            disabled={sending || !text.trim()}
            className="shrink-0 rounded-lg bg-emerald-500 px-3.5 py-2 text-xs font-semibold text-slate-950 hover:bg-emerald-400 disabled:opacity-50"
          >
            {sending ? '...' : 'Send'}
          </button>
        </form>
      ) : (
        <p className="text-center text-xs text-slate-400">
          <Link to="/login" className="font-semibold text-emerald-400 hover:underline">
            Log in
          </Link>{' '}
          to send moderated messages.
        </p>
      )}
    </div>
  );
}
