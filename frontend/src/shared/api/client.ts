import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios';
import type { LoginResponse } from '../../types/api';

/**
 * Client HTTP centralisé.
 *  - L'access token JWT est conservé UNIQUEMENT en mémoire (jamais dans localStorage).
 *  - Le refresh token est un cookie HttpOnly géré par le navigateur (withCredentials).
 *  - Sur 401 : un seul appel /auth/refresh (mutex) puis rejeu de la requête ; si échec → session expirée.
 */
export const API_BASE_URL: string = (import.meta.env.VITE_API_URL as string | undefined) || '/api/v1';

let accessToken: string | null = null;

export const tokenStore = {
  get: (): string | null => accessToken,
  set: (token: string | null): void => {
    accessToken = token;
  },
};

type SessionExpiredListener = () => void;
const sessionExpiredListeners = new Set<SessionExpiredListener>();

export function onSessionExpired(listener: SessionExpiredListener): () => void {
  sessionExpiredListeners.add(listener);
  return () => {
    sessionExpiredListeners.delete(listener);
  };
}

function emitSessionExpired(): void {
  sessionExpiredListeners.forEach((listener) => listener());
}

/** Instance sans intercepteur d'authentification (login, refresh, logout). */
export const rawApi = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: { Accept: 'application/json' },
});

/** Instance authentifiée. */
export const api = axios.create({
  baseURL: API_BASE_URL,
  withCredentials: true,
  headers: { Accept: 'application/json' },
});

api.interceptors.request.use((config) => {
  if (accessToken && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
});

let refreshInFlight: Promise<string | null> | null = null;

/** Tente de renouveler l'access token via le cookie refresh. Un seul appel concurrent. */
export function refreshSession(): Promise<string | null> {
  if (!refreshInFlight) {
    refreshInFlight = rawApi
      .post<LoginResponse>('/auth/refresh')
      .then((response) => {
        accessToken = response.data.accessToken;
        return accessToken;
      })
      .catch(() => {
        accessToken = null;
        return null;
      })
      .finally(() => {
        refreshInFlight = null;
      });
  }
  return refreshInFlight;
}

type RetriableConfig = InternalAxiosRequestConfig & { _retry?: boolean };

api.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const original = error.config as RetriableConfig | undefined;
    const status = error.response?.status;
    const url = original?.url ?? '';
    const isPublicAuthCall = url.startsWith('/auth/login') || url.startsWith('/auth/refresh');

    if (status === 401 && original && !original._retry && !isPublicAuthCall) {
      original._retry = true;
      const newToken = await refreshSession();
      if (newToken) {
        original.headers.Authorization = `Bearer ${newToken}`;
        return api(original);
      }
      emitSessionExpired();
    }
    return Promise.reject(error);
  },
);
