import type { ReactNode } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth';

interface MainLayoutProps {
  children: ReactNode;
}

export function MainLayout({ children }: MainLayoutProps) {
  const { user, isAuthenticated, logout } = useAuth();
  const navigate = useNavigate();

  const handleLogout = () => {
    logout();
    navigate('/', { replace: true });
  };

  return (
    <div className="min-h-screen bg-slate-950 text-slate-100 flex flex-col">
      <header className="sticky top-0 z-20 border-b border-slate-800 bg-slate-900/90 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-3 px-4 py-3">
          <Link to="/" className="flex shrink-0 items-center gap-2 focus:outline-none focus:ring-2 focus:ring-emerald-400 rounded-md">
            <span className="inline-block h-2.5 w-2.5 rounded-full bg-emerald-400 animate-pulse" aria-hidden="true" />
            <span className="text-base font-extrabold tracking-tight sm:text-lg">
              Krikbuzz <span className="text-emerald-400">Live</span>
            </span>
          </Link>

          <nav className="hidden items-center gap-4 text-sm md:flex" aria-label="Primary navigation">
            <Link to="/" className="text-slate-300 hover:text-emerald-400">
              Match
            </Link>
            <Link to="/leaderboard" className="text-slate-300 hover:text-emerald-400">
              Leaderboard
            </Link>
            <Link to="/chat" className="text-slate-300 hover:text-emerald-400">
              Chat
            </Link>
            {isAuthenticated && (
              <Link to="/ask" className="text-slate-300 hover:text-emerald-400">
                Ask AI
              </Link>
            )}
            {isAuthenticated && user?.role === 'FAN' && (
              <Link to="/predictions" className="text-slate-300 hover:text-emerald-400">
                Predictions
              </Link>
            )}
          </nav>

          <div className="flex shrink-0 items-center gap-2 text-xs sm:text-sm">
            {isAuthenticated && user ? (
              <>
                <Link
                  to="/account"
                  className="max-w-[100px] truncate font-medium text-slate-200 hover:text-emerald-400 sm:max-w-[150px]"
                >
                  {user.name}
                </Link>
                <span className="rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2 py-0.5 text-[10px] font-semibold text-emerald-300">
                  {user.role}
                </span>
                <button
                  type="button"
                  onClick={handleLogout}
                  className="rounded-lg border border-slate-700 px-2.5 py-1 text-xs font-medium text-slate-200 hover:border-slate-500 hover:bg-slate-800 focus:outline-none focus:ring-2 focus:ring-emerald-400"
                >
                  Logout
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  className="rounded-lg px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-emerald-400"
                >
                  Log in
                </Link>
                <Link
                  to="/signup"
                  className="rounded-lg bg-emerald-500 px-3 py-1.5 text-xs font-semibold text-slate-950 hover:bg-emerald-400"
                >
                  Sign up
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-5 sm:py-6">{children}</main>

      <footer className="hidden border-t border-slate-800 py-4 text-center text-xs text-slate-500 lg:block">
        Krikbuzz Live — Live Cricket Match Centre with AI
      </footer>
    </div>
  );
}
