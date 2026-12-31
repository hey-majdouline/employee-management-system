import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon } from '../../shared/components/Icon';
import {
  Alert,
  Badge,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  StatusBadge,
  Tabs,
  type TabItem,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import {
  ABSENCE_JUSTIFICATION,
  ABSENCE_TYPE,
  ATTENDANCE_STATUS,
  firstDayOfMonthIso,
  fmtDate,
  fmtDateTime,
  fmtDuration,
  fmtFileSize,
  fmtTime,
  fromDateTimeLocal,
  toDateTimeLocal,
  todayIso,
} from '../../shared/lib/format';
import type {
  AbsenceResponse,
  AbsenceType,
  AttendanceResponse,
  CorrectionResponse,
  EmployeeResponse,
  PageResponse,
} from '../../types/api';
import { downloadAbsenceAttachment } from './downloadJustification';

const DATE_FMT = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'short', timeStyle: 'short' });

function fmtCorrectionValue(value: string | null): string {
  if (!value) return '—';
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? '—' : DATE_FMT.format(d);
}

/* ============================================================
   Dialogue de correction d'un pointage
   ============================================================ */

function CorrectionDialog({
  record,
  onClose,
  onDone,
}: {
  record: AttendanceResponse | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [checkIn, setCheckIn] = useState('');
  const [checkOut, setCheckOut] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [loadedId, setLoadedId] = useState<number | null>(null);
  const [touched, setTouched] = useState(false);

  useEffect(() => {
    if (record && loadedId !== record.id) {
      setLoadedId(record.id);
      setCheckIn(toDateTimeLocal(record.checkInAt));
      setCheckOut(toDateTimeLocal(record.checkOutAt));
      setReason('');
      setError(null);
      setTouched(false);
    }
    if (!record && loadedId !== null) {
      setLoadedId(null);
    }
  }, [record, loadedId]);

  const missingReason = touched && reason.trim().length === 0;
  const noTimes = !checkIn && !checkOut;

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!record) return;
    setTouched(true);
    if (reason.trim().length === 0 || noTimes) return;
    setBusy(true);
    setError(null);
    try {
      await api.post(`/attendance/${record.id}/corrections`, {
        checkInAt: fromDateTimeLocal(checkIn),
        checkOutAt: fromDateTimeLocal(checkOut),
        reason: reason.trim(),
      });
      onDone(`Le pointage de ${record.employeeName} du ${fmtDate(record.workDate)} a été corrigé.`);
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={record != null}
      title="Corriger un pointage"
      onClose={() => {
        if (!busy) onClose();
      }}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="correction-form" className="btn btn-primary" disabled={busy || noTimes}>
            {busy ? 'Enregistrement…' : 'Enregistrer la correction'}
          </button>
        </>
      }
    >
      {record && (
        <form id="correction-form" onSubmit={submit} className="stack-sm" noValidate>
          <ErrorAlert error={error} />
          <div className="card" style={{ boxShadow: 'none' }}>
            <div className="card__body">
              <dl className="kv">
                <dt>Employé</dt>
                <dd>{record.employeeName}</dd>
                <dt>Journée</dt>
                <dd>{fmtDate(record.workDate)}</dd>
                <dt>Pointage actuel</dt>
                <dd>
                  Arrivée {fmtTime(record.checkInAt)} · Départ {fmtTime(record.checkOutAt)} ·{' '}
                  <StatusBadge meta={ATTENDANCE_STATUS[record.status]} />
                </dd>
              </dl>
            </div>
          </div>
          <div className="form-grid">
            <div className="field">
              <label htmlFor="corr-in">Heure d’arrivée corrigée</label>
              <input
                id="corr-in"
                type="datetime-local"
                value={checkIn}
                onChange={(event) => setCheckIn(event.target.value)}
              />
              <span className="field__hint">Laissez vide pour ne pas modifier l’arrivée.</span>
            </div>
            <div className="field">
              <label htmlFor="corr-out">Heure de départ corrigée</label>
              <input
                id="corr-out"
                type="datetime-local"
                value={checkOut}
                onChange={(event) => setCheckOut(event.target.value)}
              />
              <span className="field__hint">Laissez vide pour ne pas modifier le départ.</span>
            </div>
          </div>
          {noTimes && <span className="field__error">Renseignez au moins une heure (arrivée ou départ).</span>}
          <div className="field">
            <label htmlFor="corr-reason">Motif de la correction *</label>
            <textarea
              id="corr-reason"
              value={reason}
              maxLength={500}
              placeholder="Ex. : oubli de pointage, panne du lecteur, régularisation suite à une demande de l’employé…"
              onChange={(event) => setReason(event.target.value)}
            />
            {missingReason && <span className="field__error">Le motif de la correction est obligatoire.</span>}
          </div>
          <p className="small muted" style={{ margin: 0 }}>
            La correction est tracée (anciennes et nouvelles valeurs, auteur, motif) et une absence injustifiée automatique
            est supprimée si le pointage devient complet.
          </p>
        </form>
      )}
    </Modal>
  );
}

/* ============================================================
   Historique des corrections
   ============================================================ */

function CorrectionsDialog({
  record,
  onClose,
}: {
  record: AttendanceResponse | null;
  onClose: () => void;
}) {
  const [items, setItems] = useState<CorrectionResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);

  useEffect(() => {
    if (!record) {
      setItems([]);
      setError(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    api
      .get<CorrectionResponse[]>(`/attendance/${record.id}/corrections`)
      .then((response) => {
        if (!cancelled) setItems(response.data);
      })
      .catch((err) => {
        if (!cancelled) setError(toApiError(err));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [record]);

  return (
    <Modal
      open={record != null}
      title="Historique des corrections"
      onClose={onClose}
      wide
      footer={
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          Fermer
        </button>
      }
    >
      {record && (
        <div className="stack-sm">
          <div className="small muted">
            {record.employeeName} · {fmtDate(record.workDate)}
          </div>
          {loading ? (
            <LoadingBlock label="Chargement des corrections…" />
          ) : error ? (
            <ErrorAlert error={error} />
          ) : items.length === 0 ? (
            <EmptyState icon="clipboardCheck" title="Aucune correction">
              Ce pointage n’a jamais été corrigé.
            </EmptyState>
          ) : (
            <div className="timeline">
              {items.map((item) => (
                <div className="timeline__item" key={item.id}>
                  <div className="timeline__dot" />
                  <div className="timeline__content">
                    <div className="row-between">
                      <strong style={{ fontSize: '0.9rem' }}>Corrigé par {item.correctedByEmail ?? `#${item.correctedBy}`}</strong>
                      <span className="small muted">{fmtDateTime(item.createdAt)}</span>
                    </div>
                    <div className="small" style={{ marginTop: 4 }}>
                      Arrivée : {fmtCorrectionValue(item.oldCheckInAt)} → <strong>{fmtCorrectionValue(item.newCheckInAt)}</strong>
                      <br />
                      Départ : {fmtCorrectionValue(item.oldCheckOutAt)} → <strong>{fmtCorrectionValue(item.newCheckOutAt)}</strong>
                      <br />
                      Statut : {item.oldStatus ?? '—'} → <strong>{item.newStatus ?? '—'}</strong>
                    </div>
                    <div className="small" style={{ marginTop: 4 }}>
                      <strong>Motif :</strong> {item.reason}
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </Modal>
  );
}

/* ============================================================
   Onglet pointages
   ============================================================ */

function AttendanceTab({ canCorrect }: { canCorrect: boolean }) {
  const { hasPerm } = useAuth();
  const readAll = hasPerm('attendance:read:all');
  const [from, setFrom] = useState(firstDayOfMonthIso());
  const [to, setTo] = useState(todayIso());
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [success, setSuccess] = useState<string | null>(null);
  const [editing, setEditing] = useState<AttendanceResponse | null>(null);
  const [historyRecord, setHistoryRecord] = useState<AttendanceResponse | null>(null);

  const state = useApi<AttendanceResponse[]>(
    () =>
      api
        .get<AttendanceResponse[]>(readAll ? '/attendance' : '/attendance/team', { params: { from, to } })
        .then((r) => r.data),
    [readAll, from, to],
  );

  const filtered = useMemo(() => {
    const rows = state.data ?? [];
    const term = search.trim().toLowerCase();
    return rows.filter((row) => {
      if (statusFilter && row.status !== statusFilter) return false;
      if (term && !row.employeeName.toLowerCase().includes(term)) return false;
      return true;
    });
  }, [state.data, search, statusFilter]);

  return (
    <div className="stack">
      {success && <Alert tone="success">{success}</Alert>}
      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">{readAll ? 'Pointages de tous les employés' : 'Pointages de mon équipe'}</div>
            <div className="card__subtitle">
              Du {fmtDate(from)} au {fmtDate(to)} · {filtered.length} enregistrement(s)
            </div>
          </div>
          <div className="row" style={{ flexWrap: 'wrap' }}>
            <input
              type="search"
              placeholder="Rechercher un employé…"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              style={{ width: 190 }}
              aria-label="Rechercher un employé"
            />
            <select
              aria-label="Statut du pointage"
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value)}
              style={{ width: 150 }}
            >
              <option value="">Tous les statuts</option>
              <option value="PRESENT">Présent</option>
              <option value="OPEN">En poste</option>
              <option value="INCOMPLETE">Incomplet</option>
            </select>
            <input
              type="date"
              aria-label="Date de début"
              value={from}
              max={to}
              onChange={(event) => setFrom(event.target.value)}
              style={{ width: 145 }}
            />
            <span className="small muted">au</span>
            <input
              type="date"
              aria-label="Date de fin"
              value={to}
              min={from}
              onChange={(event) => setTo(event.target.value)}
              style={{ width: 145 }}
            />
          </div>
        </div>
        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des pointages…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : filtered.length === 0 ? (
          <EmptyState icon="clock" title="Aucun pointage trouvé">
            Aucun enregistrement ne correspond à ces critères sur la période sélectionnée.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Employé</th>
                  <th>Date</th>
                  <th>Arrivée</th>
                  <th>Départ</th>
                  <th>Statut</th>
                  <th className="num">Retard</th>
                  <th className="num">Départ anticipé</th>
                  <th className="num">Temps travaillé</th>
                  {canCorrect && <th className="actions">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filtered.map((record) => (
                  <tr key={record.id}>
                    <td style={{ fontWeight: 600 }}>{record.employeeName}</td>
                    <td>{fmtDate(record.workDate)}</td>
                    <td>{fmtTime(record.checkInAt)}</td>
                    <td>{fmtTime(record.checkOutAt)}</td>
                    <td>
                      <StatusBadge meta={ATTENDANCE_STATUS[record.status]} />
                      {record.corrected && (
                        <>
                          {' '}
                          <Badge tone="warning">Corrigé</Badge>
                        </>
                      )}
                    </td>
                    <td className="num">{record.lateMinutes > 0 ? `${record.lateMinutes} min` : '—'}</td>
                    <td className="num">{record.earlyLeaveMinutes > 0 ? `${record.earlyLeaveMinutes} min` : '—'}</td>
                    <td className="num">{fmtDuration(record.workedMinutes)}</td>
                    {canCorrect && (
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => setEditing(record)}
                          >
                            Corriger
                          </button>
                          <button
                            type="button"
                            className="btn btn-ghost btn-sm"
                            onClick={() => setHistoryRecord(record)}
                          >
                            Historique
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <CorrectionDialog
        record={editing}
        onClose={() => setEditing(null)}
        onDone={(message) => {
          setEditing(null);
          setSuccess(message);
          state.reload();
        }}
      />
      <CorrectionsDialog record={historyRecord} onClose={() => setHistoryRecord(null)} />
    </div>
  );
}

/* ============================================================
   Onglet absences
   ============================================================ */

interface AbsenceForm {
  employeeId: string;
  type: AbsenceType;
  startDate: string;
  endDate: string;
  reason: string;
}

function AbsenceDialog({
  target,
  employees,
  onClose,
  onDone,
}: {
  target: { absence: AbsenceResponse | null } | null;
  employees: EmployeeResponse[];
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const editing = target?.absence ?? null;
  const [form, setForm] = useState<AbsenceForm>({
    employeeId: '',
    type: 'JUSTIFIED',
    startDate: todayIso(),
    endDate: todayIso(),
    reason: '',
  });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  useEffect(() => {
    if (!target) return;
    setTouched(false);
    setError(null);
    if (editing) {
      setForm({
        employeeId: String(editing.employeeId),
        type: editing.type,
        startDate: editing.startDate,
        endDate: editing.endDate,
        reason: editing.reason ?? '',
      });
    } else {
      setForm({ employeeId: '', type: 'JUSTIFIED', startDate: todayIso(), endDate: todayIso(), reason: '' });
    }
  }, [target, editing]);

  const employeesForSelect = useMemo(() => {
    if (editing && !employees.some((e) => e.id === editing.employeeId)) {
      return [
        ...employees,
        {
          id: editing.employeeId,
          fullName: editing.employeeName,
        } as EmployeeResponse,
      ];
    }
    return employees;
  }, [employees, editing]);

  const invalidDates = touched && form.endDate < form.startDate;
  const missing = touched && (!form.employeeId || form.reason.trim().length === 0 || form.endDate < form.startDate);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!form.employeeId || form.reason.trim().length === 0 || form.endDate < form.startDate) return;
    setBusy(true);
    setError(null);
    const payload = {
      employeeId: Number(form.employeeId),
      startDate: form.startDate,
      endDate: form.endDate,
      type: form.type,
      reason: form.reason.trim(),
    };
    try {
      if (editing) {
        await api.patch(`/absences/${editing.id}`, payload);
      } else {
        await api.post('/absences', payload);
      }
      onDone(editing ? 'Absence mise à jour.' : 'Absence enregistrée.');
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={editing ? 'Modifier une absence' : 'Enregistrer une absence'}
      onClose={() => {
        if (!busy) onClose();
      }}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="absence-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Enregistrer l’absence'}
          </button>
        </>
      }
    >
      <form id="absence-form" onSubmit={submit} className="stack-sm" noValidate>
        <ErrorAlert error={error} />
        <div className="field">
          <label htmlFor="absence-employee">Employé *</label>
          <select
            id="absence-employee"
            value={form.employeeId}
            onChange={(event) => setForm({ ...form, employeeId: event.target.value })}
            disabled={editing != null}
            required
          >
            <option value="">— Choisir un employé —</option>
            {employeesForSelect.map((employee) => (
              <option key={employee.id} value={employee.id}>
                {employee.fullName} {employee.employeeNumber ? `(${employee.employeeNumber})` : ''}
              </option>
            ))}
          </select>
          {editing && <span className="field__hint">L’employé d’une absence existante ne peut pas être modifié.</span>}
          {missing && !form.employeeId && <span className="field__error">L’employé est obligatoire.</span>}
        </div>
        <div className="form-grid">
          <div className="field">
            <label htmlFor="absence-type">Type d’absence *</label>
            <select
              id="absence-type"
              value={form.type}
              onChange={(event) => setForm({ ...form, type: event.target.value as AbsenceType })}
            >
              <option value="JUSTIFIED">Justifiée</option>
              <option value="UNJUSTIFIED">Injustifiée</option>
            </select>
          </div>
          <div className="field">
            <label htmlFor="absence-start">Date de début *</label>
            <input
              id="absence-start"
              type="date"
              value={form.startDate}
              onChange={(event) => setForm({ ...form, startDate: event.target.value })}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="absence-end">Date de fin *</label>
            <input
              id="absence-end"
              type="date"
              value={form.endDate}
              min={form.startDate}
              onChange={(event) => setForm({ ...form, endDate: event.target.value })}
              required
            />
            {invalidDates && <span className="field__error">La date de fin doit être ≥ à la date de début.</span>}
          </div>
        </div>
        <div className="field">
          <label htmlFor="absence-reason">Motif *</label>
          <textarea
            id="absence-reason"
            value={form.reason}
            maxLength={500}
            placeholder="Ex. : arrêt maladie justifié par certificat médical, congé exceptionnel…"
            onChange={(event) => setForm({ ...form, reason: event.target.value })}
          />
          {touched && form.reason.trim().length === 0 && <span className="field__error">Le motif est obligatoire.</span>}
        </div>
      </form>
    </Modal>
  );
}

function RejectJustificationDialog({
  absence,
  onClose,
  onDone,
}: {
  absence: AbsenceResponse | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);

  useEffect(() => {
    if (absence) {
      setComment('');
      setError(null);
    }
  }, [absence]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!absence) return;
    setBusy(true);
    setError(null);
    try {
      await api.post(`/absences/${absence.id}/justification/reject`, { comment: comment.trim() || null });
      onDone(`Justification refusée pour ${absence.employeeName}.`);
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={absence != null}
      title="Refuser la justification"
      onClose={() => {
        if (!busy) onClose();
      }}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="reject-justification-form" className="btn btn-danger" disabled={busy}>
            {busy ? 'Refus…' : 'Refuser la justification'}
          </button>
        </>
      }
    >
      <form id="reject-justification-form" onSubmit={submit} className="stack-sm" noValidate>
        <ErrorAlert error={error} />
        {absence && (
          <div className="small muted">
            {absence.employeeName} — absence du {fmtDate(absence.startDate)} au {fmtDate(absence.endDate)}
            {absence.justificationReason ? ` — motif : « ${absence.justificationReason} »` : ''}
          </div>
        )}
        <div className="field">
          <label htmlFor="reject-justification-comment">Motif du refus (optionnel)</label>
          <textarea
            id="reject-justification-comment"
            value={comment}
            maxLength={500}
            placeholder="Ex. : justificatif manquant ou illisible…"
            onChange={(event) => setComment(event.target.value)}
          />
          <span className="field__hint">{comment.length}/500 caractères</span>
        </div>
      </form>
    </Modal>
  );
}

function AbsencesTab({ canManage }: { canManage: boolean }) {
  const { hasPerm } = useAuth();
  const readAll = hasPerm('attendance:read:all');
  const [from, setFrom] = useState(firstDayOfMonthIso());
  const [to, setTo] = useState(todayIso());
  const [search, setSearch] = useState('');
  const [typeFilter, setTypeFilter] = useState('');
  const [success, setSuccess] = useState<string | null>(null);
  const [actionError, setActionError] = useState<ApiErrorInfo | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [downloadingId, setDownloadingId] = useState<number | null>(null);
  const [dialog, setDialog] = useState<{ absence: AbsenceResponse | null } | null>(null);
  const [rejectTarget, setRejectTarget] = useState<AbsenceResponse | null>(null);

  const state = useApi<AbsenceResponse[]>(
    () =>
      api
        .get<AbsenceResponse[]>(readAll ? '/absences' : '/absences/team', { params: { from, to } })
        .then((r) => r.data),
    [readAll, from, to],
  );

  const canListEmployees = canManage && hasPerm('employee:read:all');
  const employeesState = useApi<PageResponse<EmployeeResponse> | null>(
    () =>
      canListEmployees
        ? api
            .get<PageResponse<EmployeeResponse>>('/employees', {
              params: { status: 'ACTIVE', page: 0, size: 100 },
            })
            .then((r) => r.data)
        : Promise.resolve(null),
    [canListEmployees],
  );

  const filtered = useMemo(() => {
    const rows = state.data ?? [];
    const term = search.trim().toLowerCase();
    return rows.filter((row) => {
      if (typeFilter && row.type !== typeFilter) return false;
      if (term && !row.employeeName.toLowerCase().includes(term)) return false;
      return true;
    });
  }, [state.data, search, typeFilter]);

  const pendingJustifications = filtered.filter((absence) => absence.justificationStatus === 'PENDING').length;

  const approveJustification = async (absence: AbsenceResponse) => {
    setBusyId(absence.id);
    setActionError(null);
    try {
      await api.post(`/absences/${absence.id}/justification/approve`, {});
      setSuccess(`Justification acceptée : l’absence de ${absence.employeeName} est désormais justifiée.`);
      state.reload();
    } catch (err) {
      setActionError(toApiError(err));
    } finally {
      setBusyId(null);
    }
  };

  const downloadAttachment = async (absence: AbsenceResponse) => {
    if (!absence.justificationAttachmentName) return;
    setDownloadingId(absence.id);
    setActionError(null);
    try {
      await downloadAbsenceAttachment(absence.id, absence.justificationAttachmentName);
    } catch (err) {
      setActionError(toApiError(err));
    } finally {
      setDownloadingId(null);
    }
  };

  return (
    <div className="stack">
      {success && <Alert tone="success">{success}</Alert>}
      {actionError && <ErrorAlert error={actionError} />}
      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">{readAll ? 'Absences de tous les employés' : 'Absences de mon équipe'}</div>
            <div className="card__subtitle">
              Du {fmtDate(from)} au {fmtDate(to)} · {filtered.length} absence(s)
              {pendingJustifications > 0 ? ` · ${pendingJustifications} justification(s) en attente` : ''}
            </div>
          </div>
          <div className="row" style={{ flexWrap: 'wrap' }}>
            {canManage && (
              <button type="button" className="btn btn-primary" onClick={() => setDialog({ absence: null })}>
                ＋ Enregistrer une absence
              </button>
            )}
            <input
              type="search"
              placeholder="Rechercher un employé…"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              style={{ width: 180 }}
              aria-label="Rechercher un employé"
            />
            <select
              aria-label="Type d’absence"
              value={typeFilter}
              onChange={(event) => setTypeFilter(event.target.value)}
              style={{ width: 150 }}
            >
              <option value="">Tous les types</option>
              <option value="JUSTIFIED">Justifiées</option>
              <option value="UNJUSTIFIED">Injustifiées</option>
            </select>
            <input
              type="date"
              aria-label="Date de début"
              value={from}
              max={to}
              onChange={(event) => setFrom(event.target.value)}
              style={{ width: 145 }}
            />
            <span className="small muted">au</span>
            <input
              type="date"
              aria-label="Date de fin"
              value={to}
              min={from}
              onChange={(event) => setTo(event.target.value)}
              style={{ width: 145 }}
            />
          </div>
        </div>
        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des absences…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : filtered.length === 0 ? (
          <EmptyState icon="calendarCheck" title="Aucune absence enregistrée">
            Aucune absence sur cette période pour ces critères.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Employé</th>
                  <th>Période</th>
                  <th>Type</th>
                  <th>Origine</th>
                  <th>Motif</th>
                  <th>Justification</th>
                  <th>Enregistrée le</th>
                  {canManage && <th className="actions">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {filtered.map((absence) => (
                  <tr key={absence.id}>
                    <td style={{ fontWeight: 600 }}>{absence.employeeName}</td>
                    <td>
                      {fmtDate(absence.startDate)} → {fmtDate(absence.endDate)}
                    </td>
                    <td>
                      <StatusBadge meta={ABSENCE_TYPE[absence.type]} />
                    </td>
                    <td>
                      <Badge tone={absence.source === 'AUTO' ? 'neutral' : 'primary'}>
                        {absence.source === 'AUTO' ? 'Automatique' : 'Saisie RH'}
                      </Badge>
                    </td>
                    <td>{absence.reason ?? '—'}</td>
                    <td>
                      {absence.justificationStatus ? (
                        <div className="stack-sm" style={{ gap: 4 }}>
                          <StatusBadge meta={ABSENCE_JUSTIFICATION[absence.justificationStatus]} />
                          {absence.justificationReason && (
                            <div className="small muted">« {absence.justificationReason} »</div>
                          )}
                          {absence.justificationStatus === 'REJECTED' && absence.justificationReviewComment && (
                            <div className="small muted">Motif du refus : {absence.justificationReviewComment}</div>
                          )}
                          {absence.justificationAttachmentName && (
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm attachment-chip"
                              style={{ alignSelf: 'flex-start', paddingLeft: 0 }}
                              disabled={downloadingId === absence.id}
                              title={`Télécharger ${absence.justificationAttachmentName}`}
                              onClick={() => downloadAttachment(absence)}
                            >
                              <Icon name="download" size={13} />
                              <span className="attachment-name">{absence.justificationAttachmentName}</span>
                              <span className="small muted">({fmtFileSize(absence.justificationAttachmentSize)})</span>
                            </button>
                          )}
                        </div>
                      ) : (
                        <span className="muted">—</span>
                      )}
                    </td>
                    <td>{fmtDateTime(absence.createdAt)}</td>
                    {canManage && (
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          {absence.justificationStatus === 'PENDING' && (
                            <>
                              <button
                                type="button"
                                className="btn btn-success btn-sm"
                                disabled={busyId === absence.id}
                                onClick={() => approveJustification(absence)}
                              >
                                Accepter
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                disabled={busyId === absence.id}
                                onClick={() => setRejectTarget(absence)}
                              >
                                Refuser
                              </button>
                            </>
                          )}
                          <button
                            type="button"
                            className="btn btn-secondary btn-sm"
                            onClick={() => setDialog({ absence })}
                          >
                            Modifier
                          </button>
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <AbsenceDialog
        target={dialog}
        employees={employeesState.data?.content ?? []}
        onClose={() => setDialog(null)}
        onDone={(message) => {
          setDialog(null);
          setSuccess(message);
          state.reload();
        }}
      />

      <RejectJustificationDialog
        absence={rejectTarget}
        onClose={() => setRejectTarget(null)}
        onDone={(message) => {
          setRejectTarget(null);
          setSuccess(message);
          state.reload();
        }}
      />
    </div>
  );
}

/* ============================================================
   Page
   ============================================================ */

export function TeamAttendancePage() {
  const { hasPerm } = useAuth();
  const canTeam = hasPerm('attendance:read:team');
  const canAll = hasPerm('attendance:read:all');
  const canCorrect = hasPerm('attendance:correct');
  const canManageAbsences = hasPerm('absence:manage');

  const tabs: TabItem<'attendance' | 'absences'>[] = [
    { id: 'attendance', label: 'Pointages' },
    { id: 'absences', label: 'Absences' },
  ];
  const [active, setActive] = useState<'attendance' | 'absences'>('attendance');

  if (!canTeam && !canAll && !canCorrect && !canManageAbsences) {
    return (
      <div className="stack">
        <PageHeader title="Suivi des présences" />
        <EmptyState icon="lock" title="Accès refusé">
          Vous n’avez pas les droits nécessaires pour consulter les pointages ou les absences.
        </EmptyState>
      </div>
    );
  }

  return (
    <div className="stack">
      <PageHeader
        title="Suivi des présences"
        subtitle="Consultez les pointages et absences de votre équipe ou de l’ensemble des employés, corrigez les pointages et régularisez les absences."
      />

      <div className="card" style={{ background: 'var(--color-surface-alt)' }}>
        <div className="card__body small muted">
          {canAll
            ? 'Vous consultez les pointages de tous les employés. '
            : 'Vous consultez les pointages des membres de votre équipe. '}
          Le pointage du jour est clôturé automatiquement en fin de journée (les journées ouvertes deviennent incomplètes) et
          les absences injustifiées sont générées automatiquement pour les jours ouvrés sans pointage ni congé approuvé. Les
          employés peuvent justifier une absence injustifiée depuis « Mon pointage » : validez ou refusez la justification dans
          l’onglet Absences.
        </div>
      </div>

      <Tabs items={tabs} active={active} onChange={setActive} />
      {active === 'attendance' ? <AttendanceTab canCorrect={canCorrect} /> : <AbsencesTab canManage={canManageAbsences} />}
    </div>
  );
}
