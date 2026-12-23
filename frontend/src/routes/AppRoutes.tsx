import { Link, Route, Routes } from 'react-router-dom';
import { MainLayout } from '../layouts/MainLayout';
import { useAuth } from '../hooks/useAuth';
import { AskPage } from '../pages/AskPage';
import { ChatPage } from '../pages/ChatPage';
import { LeaderboardPage } from '../pages/LeaderboardPage';
import { LoginPage } from '../pages/LoginPage';
import { MatchCentrePage } from '../pages/MatchCentrePage';
import { PredictionsPage } from '../pages/PredictionsPage';
import { SignupPage } from '../pages/SignupPage';
import { ProtectedRoute } from './ProtectedRoute';

function AccountSummaryPage() {
  const { user } = useAuth();
  return (
    <section className="mx-auto max-w-md rounded-xl border border-slate-800 bg-slate-900 p-6 shadow-lg">
      <h1 className="text-xl font-bold text-slate-100">Account</h1>
      <dl className="mt-4 space-y-2 text-sm">
        <div className="flex justify-between">
          <dt className="text-slate-400">Name</dt>
          <dd className="text-slate-100">{user?.name}</dd>
        </div>
        <div className="flex justify-between">
          <dt className="text-slate-400">Email</dt>
          <dd className="text-slate-100">{user?.email}</dd>
        </div>
        <div className="flex justify-between">
          <dt className="text-slate-400">Role</dt>
          <dd className="font-semibold text-emerald-400">{user?.role}</dd>
        </div>
      </dl>
      <Link to="/" className="mt-6 inline-block text-sm text-emerald-400 hover:underline">
        ← Back to Match Centre
      </Link>
    </section>
  );
}

export function AppRoutes() {
  return (
    <MainLayout>
      <Routes>
        <Route path="/" element={<MatchCentrePage />} />
        <Route path="/chat" element={<ChatPage />} />
        <Route path="/leaderboard" element={<LeaderboardPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
        <Route
          path="/ask"
          element={
            <ProtectedRoute>
              <AskPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/predictions"
          element={
            <ProtectedRoute allowedRoles={['FAN']}>
              <PredictionsPage />
            </ProtectedRoute>
          }
        />
        <Route
          path="/account"
          element={
            <ProtectedRoute>
              <AccountSummaryPage />
            </ProtectedRoute>
          }
        />
      </Routes>
    </MainLayout>
  );
}
