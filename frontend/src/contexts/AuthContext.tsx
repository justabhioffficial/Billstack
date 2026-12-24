import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { User, AuthResponse } from '../types';
import { authApi, AUTH_EXPIRED_EVENT } from '../services/api';
import { firebaseSignOut } from '../config/firebase';

interface AuthContextType {
  user: User | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (data: any) => Promise<void>;
  register: (data: any) => Promise<AuthResponse>;
  setSession: (authData: AuthResponse) => void;
  logout: () => Promise<void>;
  updateUser: (data: any) => Promise<void>;
  refreshUser: () => Promise<void>;
}

const TOKEN_KEY = 'billstack_token';
const REFRESH_TOKEN_KEY = 'billstack_refresh_token';

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<User | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const clearLocalSession = useCallback(() => {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(REFRESH_TOKEN_KEY);
    setUser(null);
  }, []);

  const setSession = useCallback((authData: AuthResponse) => {
    if (!authData?.accessToken || !authData?.refreshToken || !authData?.user) {
      throw new Error('Invalid authentication response received from server.');
    }
    localStorage.setItem(TOKEN_KEY, authData.accessToken);
    localStorage.setItem(REFRESH_TOKEN_KEY, authData.refreshToken);
    setUser(authData.user);
  }, []);

  const refreshUser = useCallback(async () => {
    const token = localStorage.getItem(TOKEN_KEY);
    if (!token) {
      setUser(null);
      return;
    }
    try {
      const res = await authApi.getCurrentUser();
      if (res.data.success) {
        setUser(res.data.data);
      }
    } catch (err: any) {
      const status = err?.response?.status;
      // Only wipe tokens on definitive auth rejection, never on transient network errors
      if (status === 401 || status === 403) {
        clearLocalSession();
      }
    }
  }, [clearLocalSession]);

  useEffect(() => {
    const initAuth = async () => {
      await refreshUser();
      setIsLoading(false);
    };
    initAuth();
  }, [refreshUser]);

  useEffect(() => {
    const handleAuthExpired = () => {
      clearLocalSession();
    };
    const handleStorageChange = (e: StorageEvent) => {
      if (e.key === TOKEN_KEY) {
        if (!e.newValue) {
          setUser(null);
        } else {
          refreshUser();
        }
      }
    };
    window.addEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);
    window.addEventListener('storage', handleStorageChange);
    return () => {
      window.removeEventListener(AUTH_EXPIRED_EVENT, handleAuthExpired);
      window.removeEventListener('storage', handleStorageChange);
    };
  }, [clearLocalSession, refreshUser]);

  const login = async (data: any) => {
    const res = await authApi.login(data);
    if (!res.data?.success || !res.data.data?.accessToken) {
      throw new Error(res.data?.message || 'Login failed.');
    }
    setSession(res.data.data);
  };

  const register = async (data: any): Promise<AuthResponse> => {
    const res = await authApi.register(data);
    if (!res.data?.success || !res.data.data) {
      throw new Error(res.data?.message || 'Registration failed.');
    }
    // Security: only persist session if backend actually issued verified tokens
    if (res.data.data.accessToken && res.data.data.refreshToken) {
      setSession(res.data.data);
    }
    return res.data.data;
  };

  const logout = async () => {
    const refreshToken = localStorage.getItem(REFRESH_TOKEN_KEY);
    try {
      await authApi.logout(refreshToken);
    } catch {
      // Always clear local session even if server is unreachable
    } finally {
      await firebaseSignOut();
      clearLocalSession();
    }
  };

  const updateUser = async (data: any) => {
    const res = await authApi.updateUser(data);
    if (res.data.success) {
      setUser(res.data.data);
    }
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated: !!user,
        isLoading,
        login,
        register,
        setSession,
        logout,
        updateUser,
        refreshUser,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used within AuthProvider');
  return context;
};
