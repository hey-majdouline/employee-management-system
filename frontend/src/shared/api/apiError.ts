import axios from 'axios';

export interface ApiErrorInfo {
  status: number;
  message: string;
  code?: string;
  fieldErrors: Record<string, string>;
}

interface ProblemBody {
  title?: string;
  detail?: string;
  code?: string;
  errors?: Record<string, string>;
  message?: string;
}

/**
 * Normalise toute erreur (ProblemDetail RFC 9457, erreur réseau, erreur JS) en structure exploitable par l'UI.
 */
export function toApiError(error: unknown): ApiErrorInfo {
  if (axios.isAxiosError(error)) {
    const status = error.response?.status ?? 0;
    const data = error.response?.data as ProblemBody | undefined;
    if (data && typeof data === 'object') {
      return {
        status,
        message: data.detail || data.message || data.title || 'Une erreur est survenue',
        code: data.code,
        fieldErrors: data.errors && typeof data.errors === 'object' ? data.errors : {},
      };
    }
    if (status === 0) {
      return {
        status: 0,
        message: 'Impossible de joindre le serveur. Vérifiez votre connexion et que le backend est démarré.',
        fieldErrors: {},
      };
    }
    return { status, message: error.message || 'Une erreur est survenue', fieldErrors: {} };
  }
  if (error instanceof Error) {
    return { status: 0, message: error.message, fieldErrors: {} };
  }
  return { status: 0, message: 'Une erreur inattendue est survenue', fieldErrors: {} };
}

export function errorMessage(error: unknown): string {
  return toApiError(error).message;
}
