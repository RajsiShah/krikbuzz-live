import { Navigate, useLocation } from 'react-router-dom';
import type { ReactNode } from 'react';
import { useAuth } from '../hooks/useAuth';
import type { UserRole } from '../types/auth';

interface ProtectedRouteProps {
  children: ReactNode;
  allowedRoles?: UserRole[];
}

export function ProtectedRoute({ children, allowedRoles }: ProtectedRouteProps) {
  const { isAuthenticated, isLoading, user } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return (
      <div className="py-12 text-center text-sm text-slate-400" role="status">
        Checking session...
      </div>
    );
  }

  if (!isAuthenticated || !user) {
    return <Navigate to="/login" state={{ from: location.pathname }} replace />;
  }

  if (allowedRoles && !allowedRoles.includes(user.role)) {
    return (
      <div className="mx-auto max-w-md rounded-xl border border-rose-500/30 bg-rose-950/30 p-6 text-center">
        <h1 className="text-lg font-bold text-rose-300">Access Denied (403)</h1>
        <p className="mt-2 text-sm text-slate-300">
          Your account role ({user.role}) does not have permission to view this page.
        </p>
      </div>
    );
  }

  return <>{children}</>;
}
