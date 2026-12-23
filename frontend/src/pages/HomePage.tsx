import { useEffect, useState } from 'react';
import { checkBackendHealth } from '../services/healthService';

type ConnectionState = 'checking' | 'connected' | 'unreachable';

export function HomePage() {
  const [status, setStatus] = useState<ConnectionState>('checking');
  const [healthText, setHealthText] = useState<string>('Checking backend...');
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const verifyConnection = async () => {
    setStatus('checking');
    setErrorMessage(null);
    setHealthText('Checking backend...');
    try {
      const response = await checkBackendHealth();
      setStatus('connected');
      setHealthText(`Backend status: ${response.status}`);
    } catch (err) {
      setStatus('unreachable');
      setHealthText('Backend unreachable');
      setErrorMessage(err instanceof Error ? err.message : 'Unable to reach /api/health');
    }
  };

  useEffect(() => {
    void verifyConnection();
  }, []);

  return (
    <section className="mx-auto max-w-2xl space-y-6 text-center">
      <div className="space-y-3">
        <p className="inline-flex items-center rounded-full border border-emerald-500/30 bg-emerald-500/10 px-3 py-1 text-xs font-semibold text-emerald-300">
          Mobile-First Live Cricket Match Centre
        </p>
        <h1 className="text-4xl font-extrabold tracking-tight sm:text-5xl">
          Welcome to <span className="text-emerald-400">Krikbuzz Live</span>
        </h1>
        <p className="text-slate-400">
          Phase 1 foundation is ready. Real-time scoreboard, ball-by-ball replay, predictions,
          moderated fan chat, and AI commentary will be added in upcoming phases.
        </p>
      </div>

      <div className="rounded-xl border border-slate-800 bg-slate-900 p-6 text-left shadow-lg">
        <div className="flex items-center justify-between gap-4">
          <div>
            <h2 className="text-sm font-semibold text-slate-300">Backend Health Check</h2>
            <p
              className={`mt-1 text-sm font-medium ${
                status === 'connected'
                  ? 'text-emerald-400'
                  : status === 'unreachable'
                    ? 'text-rose-400'
                    : 'text-amber-300'
              }`}
              role="status"
            >
              {healthText}
            </p>
            {errorMessage && (
              <p className="mt-1 text-xs text-slate-500">
                Start the Spring Boot backend on port 8080 and retry. ({errorMessage})
              </p>
            )}
          </div>
          <button
            type="button"
            onClick={() => void verifyConnection()}
            className="rounded-lg bg-emerald-500 px-4 py-2 text-sm font-semibold text-slate-950 transition hover:bg-emerald-400 focus:outline-none focus:ring-2 focus:ring-emerald-400 focus:ring-offset-2 focus:ring-offset-slate-900"
          >
            Retry
          </button>
        </div>
      </div>
    </section>
  );
}
