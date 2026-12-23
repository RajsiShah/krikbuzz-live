import { useState, type FormEvent } from 'react';
import axios from 'axios';
import { Link } from 'react-router-dom';
import { useAuth } from '../../hooks/useAuth';
import { useVoiceInput } from '../../hooks/useVoiceInput';
import { askMatch } from '../../services/askService';
import { ErrorBanner } from '../ui/StateViews';
import { VoiceMicButton } from './VoiceMicButton';

const QUICK_QUESTIONS = [
  'Current score?',
  'Who is the top scorer?',
  'Current run rate?',
  'How many wickets?',
  'Extras breakdown?',
];

interface QaEntry {
  id: number;
  question: string;
  answer: string;
}

export function AskMatchPanel({ matchId }: { matchId: string }) {
  const { isAuthenticated } = useAuth();
  const [question, setQuestion] = useState('');
  const [history, setHistory] = useState<QaEntry[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submit = async (raw: string) => {
    const trimmed = raw.trim();
    if (!trimmed || loading) return;
    setLoading(true);
    setError(null);
    try {
      const res = await askMatch(matchId, { question: trimmed });
      setHistory((prev) => [{ id: Date.now(), question: trimmed, answer: res.answer }, ...prev]);
      setQuestion('');
    } catch (err) {
      if (axios.isAxiosError(err)) {
        const message = (err.response?.data as { message?: string } | undefined)?.message;
        setError(message || 'Unable to answer right now.');
      } else {
        setError('Unable to answer right now.');
      }
    } finally {
      setLoading(false);
    }
  };

  const voice = useVoiceInput({
    lang: 'en-IN',
    maxLength: 300,
    onTranscript: (spoken) => {
      setQuestion(spoken);
      void submit(spoken);
    },
  });

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    voice.clearError();
    void submit(question);
  };

  if (!isAuthenticated) {
    return (
      <div className="space-y-3 py-6 text-center">
        <p className="text-sm text-slate-300">Log in to ask grounded questions about this match.</p>
        <Link
          to="/login"
          className="inline-block rounded-lg bg-emerald-500 px-4 py-2 text-xs font-semibold text-slate-950 hover:bg-emerald-400"
        >
          Log in to Ask AI
        </Link>
      </div>
    );
  }

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-1.5">
        {QUICK_QUESTIONS.map((q) => (
          <button
            key={q}
            type="button"
            disabled={loading}
            onClick={() => void submit(q)}
            className="rounded-full border border-slate-700 bg-slate-950 px-2.5 py-1 text-[11px] text-slate-300 hover:border-emerald-400 hover:text-emerald-300 disabled:opacity-50"
          >
            {q}
          </button>
        ))}
      </div>

      <form onSubmit={handleSubmit} className="flex gap-2">
        <input
          type="text"
          aria-label="Ask the match question"
          maxLength={300}
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder={voice.isListening ? 'Listening...' : 'Ask about score, top scorer, bowler...'}
          className="min-w-0 flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-slate-100 focus:border-emerald-400 focus:outline-none focus:ring-1 focus:ring-emerald-400"
        />
        {voice.isSupported && (
          <VoiceMicButton
            isListening={voice.isListening}
            disabled={loading}
            onClick={voice.toggleListening}
            size="sm"
          />
        )}
        <button
          type="submit"
          disabled={loading || !question.trim()}
          className="shrink-0 rounded-lg bg-emerald-500 px-3.5 py-2 text-xs font-semibold text-slate-950 hover:bg-emerald-400 disabled:opacity-50"
        >
          {loading ? '...' : 'Ask'}
        </button>
      </form>

      {voice.isListening && (
        <p className="text-xs text-rose-300" role="status">
          Listening — speak your question...
        </p>
      )}
      {voice.voiceError && <ErrorBanner message={voice.voiceError} />}
      {loading && (
        <p className="text-xs text-amber-300" role="status">
          Checking verified match stats...
        </p>
      )}
      {error && <ErrorBanner message={error} />}

      <div className="max-h-56 space-y-2 overflow-y-auto pr-1">
        {history.map((item) => (
          <div key={item.id} className="rounded-lg border border-slate-800 bg-slate-950/60 p-3 text-xs">
            <p className="font-semibold text-slate-300">Q: {item.question}</p>
            <p className="mt-1 text-emerald-200">{item.answer}</p>
          </div>
        ))}
      </div>
    </div>
  );
}
