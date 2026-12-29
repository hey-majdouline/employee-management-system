import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { api, onSessionExpired, rawApi, refreshSession, tokenStore } from '../api/client';
import { Icon } from '../components/Icon';
import type { LoginResponse, MeResponse } from '../../types/api';

interface AuthContextValue {
  user: MeResponse | null;
  booting: boolean;
  /** Vrai après une déconnexion volontaire : on ne mémorise pas la page d'origine
   *  afin que la prochaine connexion (autre rôle/compte) ouvre le tableau de bord. */
  explicitLogout: boolean;
  login: (email: string, password: string) => Promise<MeResponse>;
  logout: () => Promise<void>;
  changePassword: (currentPassword: string, newPassword: string) => Promise<void>;
  refreshMe: () => Promise<MeResponse | null>;
  hasPerm: (perm: string) => boolean;
  hasAnyPerm: (perms: string[]) => boolean;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<MeResponse | null>(null);
  const [booting, setBooting] = useState(true);
  const [explicitLogout, setExplicitLogout] = useState(false);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const loadMe = useCallback(async (): Promise<MeResponse> => {
    const response = await api.get<MeResponse>('/auth/me');
    if (mounted.current) {
      setUser(response.data);
    }
    return response.data;
  }, []);

  // Au démarrage : tentative de restauration de session via le cookie refresh (HttpOnly).
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const token = await refreshSession();
        if (token) {
          const me = await loadMe();
          if (!cancelled && mounted.current) setUser(me);
        }
      } catch {
        tokenStore.set(null);
      } finally {
        if (!cancelled && mounted.current) setBooting(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [loadMe]);

  // Si le refresh échoue sur un 401, on repasse l'utilisateur en anonyme (redirection login).
  useEffect(() => {
    return onSessionExpired(() => {
      tokenStore.set(null);
      if (mounted.current) setUser(null);
    });
  }, []);

  const login = useCallback(
    async (email: string, password: string): Promise<MeResponse> => {
      const response = await rawApi.post<LoginResponse>('/auth/login', { email, password });
      tokenStore.set(response.data.accessToken);
      try {
        const me = await loadMe();
        setExplicitLogout(false);
        return me;
      } catch (error) {
        tokenStore.set(null);
        throw error;
      }
    },
    [loadMe],
  );

  const logout = useCallback(async (): Promise<void> => {
    try {
      await api.post('/auth/logout');
    } catch {
      // Même si l'appel échoue (token expiré, réseau), on nettoie la session locale.
    } finally {
      tokenStore.set(null);
      setExplicitLogout(true);
      setUser(null);
    }
  }, []);

  const changePassword = useCallback(
    async (currentPassword: string, newPassword: string): Promise<void> => {
      const response = await api.post<LoginResponse>('/auth/change-password', { currentPassword, newPassword });
      tokenStore.set(response.data.accessToken);
      await loadMe();
    },
    [loadMe],
  );

  const refreshMe = useCallback(async (): Promise<MeResponse | null> => {
    try {
      return await loadMe();
    } catch {
      return null;
    }
  }, [loadMe]);

  const value = useMemo<AuthContextValue>(() => {
    const permissionSet = new Set(user?.permissions ?? []);
    return {
      user,
      booting,
      explicitLogout,
      login,
      logout,
      changePassword,
      refreshMe,
      hasPerm: (perm: string) => permissionSet.has(perm),
      hasAnyPerm: (perms: string[]) => perms.some((p) => permissionSet.has(p)),
    };
  }, [user, booting, explicitLogout, login, logout, changePassword, refreshMe]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth doit être utilisé à l’intérieur de <AuthProvider>');
  }
  return context;
}

/* ============================================================
   Guards de routes
   ============================================================ */

export function RequireAuth({ children }: { children: ReactNode }) {
  const { user, booting, explicitLogout } = useAuth();
  const location = useLocation();

  if (booting) {
    return (
      <div className="full-screen-center">
        <div className="spinner-wrap">
          <div className="spinner" aria-hidden="true" />
          <span>Chargement de votre session…</span>
        </div>
      </div>
    );
  }
  if (!user) {
    // Déconnexion explicite : pas de page « from » pour repartir sur le tableau de bord
    // du nouveau rôle ; sinon on conserve la page demandée (lien profond / session expirée).
    return (
      <Navigate
        to="/login"
        replace
        state={explicitLogout ? undefined : { from: location.pathname + location.search }}
      />
    );
  }
  if (user.mustChangePassword && location.pathname !== '/change-password') {
    return <Navigate to="/change-password" replace />;
  }
  return <>{children}</>;
}

/**
 * Vérifie qu'au moins une des permissions listées est présente.
 * Par défaut : une seule permission suffit. `requireAll` exige toutes les permissions.
 */
export function RequirePermission({
  perms,
  requireAll = false,
  children,
}: {
  perms: string[];
  requireAll?: boolean;
  children: ReactNode;
}) {
  const { hasPerm, hasAnyPerm } = useAuth();
  const allowed = requireAll ? perms.every((p) => hasPerm(p)) : hasAnyPerm(perms);
  if (!allowed) {
    return (
      <div className="card">
        <div className="card__body">
          <div className="empty-state">
            <div className="empty-state__icon" aria-hidden="true">
              <Icon name="lock" size={28} strokeWidth={1.5} />
            </div>
            <strong>Accès refusé</strong>
            Vous n’avez pas les droits nécessaires pour consulter cette page.
          </div>
        </div>
      </div>
    );
  }
  return <>{children}</>;
}
