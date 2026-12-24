import { describe, expect, it } from 'vitest';
import { errorMessage, toApiError } from './apiError';

function axiosError(status: number | null, data?: unknown, message = 'Request failed') {
  return {
    isAxiosError: true,
    message,
    response: status == null ? undefined : { status, data },
  };
}

describe('toApiError', () => {
  it('extrait un ProblemDetail RFC 9457 (detail, code, errors)', () => {
    const info = toApiError(
      axiosError(422, {
        title: 'Unprocessable Entity',
        detail: 'Solde de congé insuffisant',
        code: 'LEAVE_BALANCE_INSUFFICIENT',
        errors: { endDate: 'La date de fin doit être après la date de début' },
      }),
    );
    expect(info).toEqual({
      status: 422,
      message: 'Solde de congé insuffisant',
      code: 'LEAVE_BALANCE_INSUFFICIENT',
      fieldErrors: { endDate: 'La date de fin doit être après la date de début' },
    });
  });

  it('retombe sur message puis title quand detail est absent', () => {
    expect(toApiError(axiosError(400, { message: 'Requête invalide' })).message).toBe('Requête invalide');
    expect(toApiError(axiosError(404, { title: 'Not Found' })).message).toBe('Not Found');
    expect(toApiError(axiosError(500, {})).message).toBe('Une erreur est survenue');
  });

  it('signale un serveur injoignable (status 0)', () => {
    const info = toApiError(axiosError(null));
    expect(info.status).toBe(0);
    expect(info.message).toContain('Impossible de joindre le serveur');
  });

  it('normalise une erreur JS classique et une valeur inconnue', () => {
    expect(toApiError(new Error('Boom'))).toEqual({ status: 0, message: 'Boom', fieldErrors: {} });
    expect(toApiError('texte')).toEqual({
      status: 0,
      message: 'Une erreur inattendue est survenue',
      fieldErrors: {},
    });
  });

  it('errorMessage retourne le message normalisé', () => {
    expect(errorMessage(new Error('Réseau'))).toBe('Réseau');
  });
});
