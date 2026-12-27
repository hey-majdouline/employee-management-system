import { describe, expect, it } from 'vitest';
import {
  fmtDate,
  fmtDateTime,
  fmtDuration,
  fmtFileSize,
  fmtMoney,
  fmtTime,
  fromDateTimeLocal,
  initials,
  roleLabel,
  toDateTimeLocal,
  LEAVE_STATUS,
  GENDER_LABELS,
} from './format';

describe('format — dates', () => {
  it('formate une date pure en date locale française sans décalage UTC', () => {
    expect(fmtDate('2026-12-23')).toBe('23/12/2026');
  });

  it('retourne un tiret pour une date absente ou invalide', () => {
    expect(fmtDate(null)).toBe('—');
    expect(fmtDate(undefined)).toBe('—');
    expect(fmtDate('pas-une-date')).toBe('—');
  });

  it('formate une date-heure et une heure', () => {
    expect(fmtDateTime('2026-01-05T09:07:00')).toBe('05/01/2026 09:07');
    expect(fmtTime('2026-01-05T09:07:00')).toBe('09:07');
    expect(fmtTime(null)).toBe('—');
  });

  it('fait un aller-retour datetime-local → ISO → datetime-local', () => {
    const iso = fromDateTimeLocal('2026-03-10T08:30');
    expect(iso).toBeTruthy();
    expect(toDateTimeLocal(iso)).toBe('2026-03-10T08:30');
  });

  it('retourne null pour une valeur datetime-local vide ou invalide', () => {
    expect(fromDateTimeLocal('')).toBeNull();
    expect(fromDateTimeLocal('xx')).toBeNull();
    expect(toDateTimeLocal(null)).toBe('');
  });
});

describe('format — nombres et durées', () => {
  it('formate une durée en heures/minutes', () => {
    expect(fmtDuration(0)).toBe('0 min');
    expect(fmtDuration(45)).toBe('45 min');
    expect(fmtDuration(90)).toBe('1 h 30');
    expect(fmtDuration(480)).toBe('8 h 00');
    expect(fmtDuration(null)).toBe('—');
  });

  it('formate une taille de fichier', () => {
    expect(fmtFileSize(null)).toBe('—');
    expect(fmtFileSize(512)).toBe('512 o');
    expect(fmtFileSize(1500)).toBe('1.5 Ko');
    expect(fmtFileSize(2 * 1024 * 1024)).toBe('2.0 Mo');
  });

  it('formate un montant en MAD', () => {
    expect(fmtMoney(null)).toBe('—');
    const formatted = fmtMoney(2500);
    expect(formatted).toContain('2');
    expect(formatted).toContain('500,00');
    expect(formatted).toContain('MAD');
  });
});

describe('format — libellés', () => {
  it('calcule les initiales', () => {
    expect(initials('Amina Ben Salah')).toBe('AS');
    expect(initials('Nadia')).toBe('NA');
    expect(initials('')).toBe('?');
    expect(initials(null)).toBe('?');
  });

  it('traduit les rôles avec repli sur le code', () => {
    expect(roleLabel('HR_MANAGER')).toBe('Responsable RH');
    expect(roleLabel('EMPLOYEE')).toBe('Employé');
    expect(roleLabel('INCONNU')).toBe('INCONNU');
    expect(roleLabel(null)).toBe('—');
  });

  it('expose les libellés de statuts et de genres', () => {
    expect(LEAVE_STATUS.PENDING_MANAGER.label).toBe('En attente manager');
    expect(LEAVE_STATUS.APPROVED.tone).toBe('success');
    expect(GENDER_LABELS.FEMALE).toBe('Femme');
  });
});
