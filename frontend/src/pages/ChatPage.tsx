import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import axios from 'axios';
import { Link } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';
import { useMatchWebSocket } from '../hooks/useMatchWebSocket';
import { getRecentChat, sendChatMessage } from '../services/chatService';
import type { ChatMessageDto } from '../types/chat';
import { mergeChatMessages } from '../utils/chatMerge';

const MATCH_ID = 'demo';

export function ChatPage() {
  const { isAuthenticated } = useAuth();
  const [messages, setMessages] = useState<ChatMessageDto[]>([]);
  const [text, setText] = useState('');
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const isMountedRef = useRef(true);
  const syncRequestIdRef = useRef(0);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  const appendUnique = useCallback((incoming: ChatMessageDto) => {
    setMessages((prev) => mergeChatMessages(prev, [incoming]));
  }, []);

  const syncChatHistory = useCallback(async (isInitial = false) => {
    const requestId = ++syncRequestIdRef.current;
    try {
      const res = await getRecentChat(MATCH_ID, 50);
      if (!isMountedRef.current || requestId !== syncRequestIdRef.current) {
        return;
      }
      setMessages((prev) => mergeChatMessages(prev, res.messages));
    } catch {
      if (isInitial && isMountedRef.current && requestId === syncRequestIdRef.current) {
        setError('Unable to load chat history.');
      }
    } finally {
      if (isMountedRef.current && requestId === syncRequestIdRef.current) {
        setLoading(false);
      }
    }
  }, []);

  useEffect(() => {
    void syncChatHistory(true);
  }, [syncChatHistory]);

  useMatchWebSocket({
    matchId: MATCH_ID,
    onSyncComplete: () => {
      void syncChatHistory(false);
    },
    onChat: (event) => appendUnique(event.message),
  });

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    const trimmed = text.trim();
    if (!trimmed || sending) return;

    setError(null);
    setSending(true);
    try {
      const saved = await sendChatMessage(MATCH_ID, { text: trimmed });
      appendUnique(saved);
      setText('');
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        const status = err.response?.status;
        if (status === 422) {
          setError(message || 'Message blocked by moderation policy.');
        } else if (status === 429) {
          setError(message || 'You are sending messages too fast. Please wait a few seconds.');
        } else if (status === 503) {
          setError(message || 'Chat moderation is temporarily unavailable.');
        } else {
          setError(message || 'Could not send message.');
        }
      } else {
        setError('Could not send message right now.');
      }
    } finally {
      setSending(false);
    }
  };

  return (
    <section className="mx-auto max-w-2xl space-y-4">
      <div>
        <h1 className="text-2xl font-bold text-slate-100">Live Fan Chat</h1>
        <p className="mt-1 text-sm text-slate-400">
          AI-moderated chat for the demo match. Limit: 5 messages every 10 seconds.
        </p>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900 p-4 space-y-3 min-h-[280px] max-h-[420px] overflow-y-auto">
        {loading ? (
          <p className="text-sm text-slate-400">Loading chat...</p>
        ) : messages.length === 0 ? (
          <p className="text-sm text-slate-400">No messages yet. Start the conversation!</p>
        ) : (
          messages.map((m) => (
            <div key={m.id} className="rounded-lg bg-slate-950/70 px-3 py-2 text-sm">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-emerald-300">{m.userName}</span>
                <span className="text-xs text-slate-500">
                  {new Date(m.createdAt).toLocaleTimeString()}
                </span>
              </div>
              <p className="mt-0.5 text-slate-200">{m.text}</p>
            </div>
          ))
        )}
      </div>

      {error && (
        <p className="rounded-lg border border-rose-500/30 bg-rose-950/40 px-3 py-2 text-sm text-rose-300" role="alert">
          {error}
        </p>
      )}

      {isAuthenticated ? (
        <form onSubmit={handleSubmit} className="flex gap-2">
          <input
            type="text"
            maxLength={300}
            value={text}
            onChange={(e) => setText(e.target.value)}
            placeholder="Say something about the match..."
            className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 focus:border-emerald-400 focus:outline-none focus:ring-1 focus:ring-emerald-400"
          />
          <button
            type="submit"
            disabled={sending || !text.trim()}
            className="rounded-lg bg-emerald-500 px-4 py-2 text-sm font-semibold text-slate-950 hover:bg-emerald-400 disabled:opacity-60"
          >
            {sending ? 'Sending...' : 'Send'}
          </button>
        </form>
      ) : (
        <p className="text-sm text-slate-400">
          <Link to="/login" className="font-medium text-emerald-400 hover:underline">
            Log in
          </Link>{' '}
          to join the live chat.
        </p>
      )}
    </section>
  );
}
