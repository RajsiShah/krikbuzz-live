import { useState, type FormEvent } from 'react';
import axios from 'axios';
import { VoiceMicButton } from '../components/ask/VoiceMicButton';
import { useVoiceInput } from '../hooks/useVoiceInput';
import { askMatch } from '../services/askService';

const MATCH_ID = 'demo';
const SUGGESTIONS = [
  'What is the current score?',
  'Who is the top scorer?',
  'What is the current run rate?',
  'How many wickets have fallen?',
  'How many overs have been completed?',
];

export function AskPage() {
  const [question, setQuestion] = useState('');
  const [answer, setAnswer] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submitQuestion = async (q: string) => {
    const trimmed = q.trim();
    if (!trimmed || loading) return;
    setLoading(true);
    setError(null);
    setAnswer(null);
    try {
      const res = await askMatch(MATCH_ID, { question: trimmed });
      setAnswer(res.answer);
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
      void submitQuestion(spoken);
    },
  });

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    voice.clearError();
    void submitQuestion(question);
  };

  return (
    <section className="mx-auto max-w-2xl space-y-5">
      <div>
        <h1 className="text-2xl font-bold text-slate-100">Ask the Match</h1>
        <p className="mt-1 text-sm text-slate-400">
          Answers are grounded strictly in verified match data. Limit: 10 questions per minute.
        </p>
      </div>

      <div className="flex flex-wrap gap-2">
        {SUGGESTIONS.map((s) => (
          <button
            key={s}
            type="button"
            onClick={() => {
              setQuestion(s);
              void submitQuestion(s);
            }}
            className="rounded-full border border-slate-700 bg-slate-900 px-3 py-1 text-xs text-slate-300 hover:border-emerald-400 hover:text-emerald-300"
          >
            {s}
          </button>
        ))}
      </div>

      <form onSubmit={handleSubmit} className="flex gap-2">
        <input
          type="text"
          maxLength={300}
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder={
            voice.isListening
              ? 'Listening...'
              : 'Ask about score, top scorer, run rate, wickets, extras...'
          }
          className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-100 focus:border-emerald-400 focus:outline-none focus:ring-1 focus:ring-emerald-400"
        />
        {voice.isSupported && (
          <VoiceMicButton
            isListening={voice.isListening}
            disabled={loading}
            onClick={voice.toggleListening}
            size="md"
          />
        )}
        <button
          type="submit"
          disabled={loading || !question.trim()}
          className="rounded-lg bg-emerald-500 px-4 py-2 text-sm font-semibold text-slate-950 hover:bg-emerald-400 disabled:opacity-60"
        >
          {loading ? 'Asking...' : 'Ask'}
        </button>
      </form>

      {voice.isListening && (
        <p className="text-sm text-rose-300" role="status">
          Listening — speak your question...
        </p>
      )}
      {voice.voiceError && (
        <p className="rounded-lg border border-rose-500/30 bg-rose-950/40 px-3 py-2 text-sm text-rose-300" role="alert">
          {voice.voiceError}
        </p>
      )}
      {error && (
        <p className="rounded-lg border border-rose-500/30 bg-rose-950/40 px-3 py-2 text-sm text-rose-300" role="alert">
          {error}
        </p>
      )}

      {answer && (
        <div className="rounded-xl border border-slate-800 bg-slate-900 p-5 text-sm text-slate-100" role="status">
          <h2 className="text-xs font-semibold uppercase tracking-wider text-emerald-400">Answer</h2>
          <p className="mt-2 leading-relaxed">{answer}</p>
        </div>
      )}
    </section>
  );
}
