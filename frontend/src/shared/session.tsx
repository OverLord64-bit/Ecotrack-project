import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';

export interface SessionUser { id: string; displayName: string; role: 'CITIZEN' | 'AGENT' }

interface SessionApi {
  me: () => Promise<SessionUser>;
  logout: () => Promise<void>;
  setUnauthorizedHandler: (handler: () => void) => void;
}

interface SessionState {
  user: SessionUser | null | undefined;   // undefined while checking
  signedIn: (user: SessionUser) => void;
  signOut: () => Promise<void>;
}

const SessionContext = createContext<SessionState | null>(null);

/** Holds who is signed in to THIS space (citizen or agent); each app has its own provider and its own API. */
export function SessionProvider({ api, children }: { api: SessionApi; children: ReactNode }) {
  const [user, setUser] = useState<SessionUser | null | undefined>(undefined);

  useEffect(() => {
    api.setUnauthorizedHandler(() => setUser(null));
    api.me().then(setUser).catch(() => setUser(null));
  }, [api]);

  const signOut = useCallback(async () => {
    try { await api.logout(); } finally { setUser(null); }
  }, [api]);

  return <SessionContext.Provider value={{ user, signedIn: setUser, signOut }}>{children}</SessionContext.Provider>;
}

export function useSession() {
  const value = useContext(SessionContext);
  if (!value) throw new Error('useSession must be used inside SessionProvider');
  return value;
}

/** Shows its children only to a signed-in user; everyone else is sent to this space's login page. */
export function RequireSession({ children, loading }: { children: ReactNode; loading: ReactNode }) {
  const { user } = useSession();
  const location = useLocation();
  if (user === undefined) return <>{loading}</>;
  if (user === null) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  return <>{children}</>;
}
