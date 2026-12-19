import { createContext, useContext, useEffect, useState } from 'react';
import { api, tokenStorage } from '../api/client';

const AuthContext = createContext(null);

/** Keeps track of the logged-in user and makes it available to every component via useAuth(). */
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  // True until we know whether a saved token is still valid
  const [checkingSession, setCheckingSession] = useState(Boolean(tokenStorage.get()));

  // On page load, restore the session from a saved token
  useEffect(() => {
    if (!tokenStorage.get()) return;

    api.getProfile()
      .then(setUser)
      .catch(() => tokenStorage.clear())
      .finally(() => setCheckingSession(false));
  }, []);

  const startSession = ({ token, user }) => {
    tokenStorage.set(token);
    setUser(user);
  };

  const value = {
    user,
    isAdmin: user?.role === 'ADMIN',
    checkingSession,
    login: async (credentials) => startSession(await api.login(credentials)),
    register: async (details) => startSession(await api.register(details)),
    logout: () => {
      tokenStorage.clear();
      setUser(null);
    },
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  return useContext(AuthContext);
}
