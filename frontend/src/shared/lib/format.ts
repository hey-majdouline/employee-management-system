import type {
  AbsenceJustificationStatus,
  AbsenceType,
  AttendanceStatus,
  DocumentStatus,
  EmployeeStatus,
  LeaveStatus,
} from '../../types/api';

/* ---------------------------------- Dates ---------------------------------- */

const dateFmt = new Intl.DateTimeFormat('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
const dateTimeFmt = new Intl.DateTimeFormat('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
const longDateFmt = new Intl.DateTimeFormat('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });
const weekdayFmt = new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });

function parseDate(value: string | null | undefined): Date | null {
  if (!value) return null;
  // Une date pure "YYYY-MM-DD" est interprétée en heure locale (évite le décalage UTC).
  const dateOnly = /^\d{4}-\d{2}-\d{2}$/.test(value);
  const date = dateOnly ? new Date(`${value}T00:00:00`) : new Date(value);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function fmtDate(value: string | null | undefined): string {
  const d = parseDate(value);
  return d ? dateFmt.format(d) : '—';
}

export function fmtLongDate(value: string | null | undefined): string {
  const d = parseDate(value);
  return d ? longDateFmt.format(d) : '—';
}

export function fmtWeekdayDate(value: string | null | undefined): string {
  const d = parseDate(value);
  return d ? weekdayFmt.format(d) : '—';
}

export function fmtDateTime(value: string | null | undefined): string {
  const d = parseDate(value);
  return d ? dateTimeFmt.format(d) : '—';
}

export function fmtTime(value: string | null | undefined): string {
  const d = parseDate(value);
  if (!d) return '—';
  return d.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
}

/** Date locale au format YYYY-MM-DD (sans décalage UTC). */
export function toIsoDate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function todayIso(): string {
  return toIsoDate(new Date());
}

export function firstDayOfMonthIso(): string {
  const now = new Date();
  return toIsoDate(new Date(now.getFullYear(), now.getMonth(), 1));
}

/** Convertit un Instant ISO en valeur pour <input type="datetime-local"> (heure locale). */
export function toDateTimeLocal(iso: string | null | undefined): string {
  const d = parseDate(iso);
  if (!d) return '';
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

/** Convertit une valeur datetime-local en Instant ISO UTC (ou null si vide). */
export function fromDateTimeLocal(value: string): string | null {
  if (!value) return null;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
}

export function fmtDuration(minutes: number | null | undefined): string {
  if (minutes == null) return '—';
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m} min`;
  return `${h} h ${String(m).padStart(2, '0')}`;
}

export function fmtFileSize(bytes: number | null | undefined): string {
  if (bytes == null) return '—';
  if (bytes < 1024) return `${bytes} o`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} Ko`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} Mo`;
}

/* --------------------------------- Nombres --------------------------------- */

export function fmtNumber(value: number | null | undefined, maxDecimals = 2): string {
  if (value == null) return '—';
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: maxDecimals }).format(value);
}

export function fmtMoney(value: number | null | undefined, currency = 'MAD'): string {
  if (value == null) return '—';
  return `${new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(value)} ${currency}`;
}

export function initials(name: string | null | undefined): string {
  if (!name) return '?';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0]}${parts[parts.length - 1][0]}`.toUpperCase();
}

/* -------------------------------- Libellés --------------------------------- */

export const ROLE_LABELS: Record<string, string> = {
  ADMIN: 'Administrateur',
  HR_MANAGER: 'Responsable RH',
  MANAGER: 'Manager',
  EMPLOYEE: 'Employé',
};

export function roleLabel(code: string | null | undefined): string {
  if (!code) return '—';
  return ROLE_LABELS[code] ?? code;
}

type BadgeTone = 'neutral' | 'success' | 'warning' | 'danger' | 'info' | 'primary';

export interface StatusMeta {
  label: string;
  tone: BadgeTone;
}

export const LEAVE_STATUS: Record<LeaveStatus, StatusMeta> = {
  PENDING_MANAGER: { label: 'En attente manager', tone: 'warning' },
  PENDING_HR: { label: 'En attente RH', tone: 'info' },
  APPROVED: { label: 'Approuvée', tone: 'success' },
  REJECTED_BY_MANAGER: { label: 'Refusée par le manager', tone: 'danger' },
  REJECTED_BY_HR: { label: 'Refusée par les RH', tone: 'danger' },
  CANCELLED: { label: 'Annulée', tone: 'neutral' },
};

export const DOCUMENT_STATUS: Record<DocumentStatus, StatusMeta> = {
  PENDING: { label: 'En attente', tone: 'warning' },
  APPROVED: { label: 'Approuvée', tone: 'success' },
  REJECTED: { label: 'Refusée', tone: 'danger' },
  CANCELLED: { label: 'Annulée', tone: 'neutral' },
};

export const ATTENDANCE_STATUS: Record<AttendanceStatus, StatusMeta> = {
  OPEN: { label: 'En poste', tone: 'info' },
  PRESENT: { label: 'Présent', tone: 'success' },
  INCOMPLETE: { label: 'Incomplet', tone: 'warning' },
};

export const ABSENCE_TYPE: Record<AbsenceType, StatusMeta> = {
  JUSTIFIED: { label: 'Justifiée', tone: 'info' },
  UNJUSTIFIED: { label: 'Injustifiée', tone: 'danger' },
};

export const ABSENCE_JUSTIFICATION: Record<AbsenceJustificationStatus, StatusMeta> = {
  PENDING: { label: 'Justification en attente', tone: 'warning' },
  APPROVED: { label: 'Justification acceptée', tone: 'success' },
  REJECTED: { label: 'Justification refusée', tone: 'danger' },
};

export const EMPLOYEE_STATUS: Record<EmployeeStatus, StatusMeta> = {
  ACTIVE: { label: 'Actif', tone: 'success' },
  ARCHIVED: { label: 'Archivé', tone: 'neutral' },
};

export const GENDER_LABELS: Record<string, string> = {
  MALE: 'Homme',
  FEMALE: 'Femme',
  UNSPECIFIED: 'Non précisé',
};

export const LEAVE_ACTION_LABELS: Record<string, string> = {
  SUBMITTED: 'Demande soumise',
  MANAGER_APPROVED: 'Validée par le manager',
  MANAGER_REJECTED: 'Refusée par le manager',
  HR_APPROVED: 'Approuvée par les RH',
  HR_REJECTED: 'Refusée par les RH',
  CANCELLED: 'Annulée',
  REASSIGNED: 'Réaffectée (changement de manager)',
};

export const DOCUMENT_STATUS_ORDER: DocumentStatus[] = ['PENDING', 'APPROVED', 'REJECTED', 'CANCELLED'];

/* ------------------------------ Dates rapides ------------------------------ */

export function daysAgoIso(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() - days);
  return toIsoDate(d);
}
