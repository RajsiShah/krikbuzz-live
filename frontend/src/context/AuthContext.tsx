import { createContext, useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { AUTH_TOKEN_KEY, AUTH_USER_KEY, setUnauthorizedHandler } from '../services/apiClient';
import * as authService from '../services/authService';
import type { AuthUser, LoginRequest, SignupRequest } from '../types/auth';

export interface AuthContextValue {
  user: AuthUser | null;
  token: string | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (payload: LoginRequest) => Promise<void>;
  signup: (payload: SignupRequest) => Promise<void>;
  logout: () => void;
}

export const AuthContext = createContext<AuthContextValue | undefined>(undefined);

/**
 * UX-only JWT expiration check. Backend signature and expiration verification
 * remain strictly authoritative for every API call.
 */
function isTokenExpiredForUx(token: string): boolean {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return true;
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const json = atob(base64);
    const payload = JSON.parse(json) as { exp?: number };
    if (typeof payload.exp !== 'number') return true;
    return payload.exp * 1000 <= Date.now();
  } catch {
    return true;
  }
}

function clearStoredAuth() {
  localStorage.removeItem(AUTH_TOKEN_KEY);
  localStorage.removeItem(AUTH_USER_KEY);
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(null);
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  const logout = useCallback(() => {
    clearStoredAuth();
    setToken(null);
    setUser(null);
  }, []);

  useEffect(() => {
    const storedToken = localStorage.getItem(AUTH_TOKEN_KEY);
    const storedUserRaw = localStorage.getItem(AUTH_USER_KEY);

    if (storedToken && storedUserRaw && !isTokenExpiredForUx(storedToken)) {
      try {
        const parsedUser = JSON.parse(storedUserRaw) as AuthUser;
        setToken(storedToken);
        setUser(parsedUser);
      } catch {
        clearStoredAuth();
      }
    } else if (storedToken || storedUserRaw) {
      clearStoredAuth();
    }
    setIsLoading(false);
  }, []);

  useEffect(() => {
    setUnauthorizedHandler(logout);
    return () => setUnauthorizedHandler(null);
  }, [logout]);

  const persistSession = useCallback((newToken: string, newUser: AuthUser) => {
    localStorage.setItem(AUTH_TOKEN_KEY, newToken);
    localStorage.setItem(AUTH_USER_KEY, JSON.stringify(newUser));
    setToken(newToken);
    setUser(newUser);
  }, []);

  const login = useCallback(
    async (payload: LoginRequest) => {
      const response = await authService.login(payload);
      persistSession(response.token, response.user);
    },
    [persistSession]
  );

  const signup = useCallback(
    async (payload: SignupRequest) => {
      const response = await authService.signup(payload);
      persistSession(response.token, response.user);
    },
    [persistSession]
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      token,
      isAuthenticated: Boolean(token && user),
      isLoading,
      login,
      signup,
      logout,
    }),
    [user, token, isLoading, login, signup, logout]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
