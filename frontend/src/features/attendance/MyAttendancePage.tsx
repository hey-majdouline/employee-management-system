import { useEffect, useMemo, useRef, useState, type CSSProperties, type FormEvent } from 'react';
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
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import {
  ABSENCE_JUSTIFICATION,
  ABSENCE_TYPE,
  ATTENDANCE_STATUS,
  firstDayOfMonthIso,
  fmtDate,
  fmtDuration,
  fmtFileSize,
  fmtTime,
  fmtWeekdayDate,
  todayIso,
} from '../../shared/lib/format';
import type { AbsenceResponse, AttendanceResponse } from '../../types/api';
import { downloadAbsenceAttachment } from './downloadJustification';

const ATTACHMENT_ACCEPT = '.pdf,.png,.jpg,.jpeg,.webp,.doc,.docx,.odt';
const ATTACHMENT_EXT_RE = /\.(pdf|png|jpe?g|webp|docx?|odt)$/i;
const ATTACHMENT_MAX_BYTES = 10 * 1024 * 1024;

/* ============================================================
   Dialogue de justification d'une absence
   ============================================================ */

function JustifyAbsenceDialog({
  absence,
  onClose,
  onDone,
}: {
  absence: AbsenceResponse | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [reason, setReason] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (absence) {
      setReason('');
      setFile(null);
      setFileError(null);
      setError(null);
      setTouched(false);
    }
  }, [absence]);

  const clearFile = () => {
    setFile(null);
    setFileError(null);
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  const handleFileChange = (selected: File | null) => {
    if (!selected) {
      clearFile();
      return;
    }
    if (!ATTACHMENT_EXT_RE.test(selected.name)) {
      setFile(null);
      setFileError('Format non autorisé. Choisissez un PDF, une image (JPG, PNG, WEBP), un document Word (DOC, DOCX) ou ODT.');
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }
    if (selected.size > ATTACHMENT_MAX_BYTES) {
      setFile(null);
      setFileError('La pièce jointe ne doit pas dépasser 10 Mo.');
      if (fileInputRef.current) fileInputRef.current.value = '';
      return;
    }
    setFileError(null);
    setFile(selected);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!absence || reason.trim().length === 0) return;
    setBusy(true);
    setError(null);
    try {
      if (file) {
        const form = new FormData();
        form.append('reason', reason.trim());
        form.append('file', file);
        await api.post(`/absences/${absence.id}/justification`, form);
      } else {
        await api.post(`/absences/${absence.id}/justification`, { reason: reason.trim() });
      }
      onDone(
        file
          ? 'Votre justification et sa pièce jointe ont été envoyées au service RH. Elle sera examinée prochainement.'
          : 'Votre justification a été envoyée au service RH. Elle sera examinée prochainement.',
      );
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={absence != null}
      title="Justifier mon absence"
      onClose={() => {
        if (!busy) onClose();
      }}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="justify-absence-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Envoi…' : 'Envoyer la justification'}
          </button>
        </>
      }
    >
      <form id="justify-absence-form" onSubmit={submit} className="stack-sm" noValidate>
        <ErrorAlert error={error} />
        <Alert tone="info">
          Votre demande sera examinée par le service RH. L’absence reste injustifiée jusqu’à sa validation.
        </Alert>
        {absence && (
          <div className="small muted">
            Absence du <strong>{fmtDate(absence.startDate)}</strong> au <strong>{fmtDate(absence.endDate)}</strong>
            {absence.reason ? ` — motif initial : ${absence.reason}` : ''}
          </div>
        )}
        {absence?.justificationStatus === 'REJECTED' && absence.justificationReviewComment && (
          <Alert tone="warning">Justification précédente refusée : {absence.justificationReviewComment}</Alert>
        )}
        <div className="field">
          <label htmlFor="justification-reason">Motif de la justification *</label>
          <textarea
            id="justification-reason"
            value={reason}
            maxLength={500}
            placeholder="Ex. : arrêt maladie (certificat médical), rendez-vous médical, événement familial…"
            onChange={(event) => setReason(event.target.value)}
            required
          />
          {touched && reason.trim().length === 0 && (
            <span className="field__error">Le motif de justification est obligatoire.</span>
          )}
          <span className="field__hint">{reason.length}/500 caractères</span>
        </div>
        <div className="field">
          <label htmlFor="justification-file">Pièce jointe justificative (facultative)</label>
          <input
            ref={fileInputRef}
            id="justification-file"
            type="file"
            accept={ATTACHMENT_ACCEPT}
            onChange={(event) => handleFileChange(event.target.files?.[0] ?? null)}
            disabled={busy}
          />
          {fileError && <span className="field__error">{fileError}</span>}
          {file ? (
            <div className="row" style={{ justifyContent: 'space-between' }}>
              <span className="small muted">
                Sélectionné : <strong>{file.name}</strong> ({fmtFileSize(file.size)})
              </span>
              <button type="button" className="btn btn-ghost btn-sm" onClick={clearFile} disabled={busy}>
                Retirer
              </button>
            </div>
          ) : (
            <span className="field__hint">
              PDF, image (JPG, PNG, WEBP), Word (DOC, DOCX) ou ODT — 10 Mo max. Ex. : certificat médical, arrêt de travail,
              convocation…
            </span>
          )}
          {absence?.justificationAttachmentName && !file && (
            <span className="field__hint">
              Pièce jointe actuelle : {absence.justificationAttachmentName} (elle sera conservée si vous n’en choisissez pas une
              autre).
            </span>
          )}
        </div>
      </form>
    </Modal>
  );
}

export function MyAttendancePage() {
  const { hasPerm } = useAuth();
  const [from, setFrom] = useState(firstDayOfMonthIso());
  const [to, setTo] = useState(todayIso());
  const [success, setSuccess] = useState<string | null>(null);
  const [downloadError, setDownloadError] = useState<ApiErrorInfo | null>(null);
  const [downloadingId, setDownloadingId] = useState<number | null>(null);
  const [justifyTarget, setJustifyTarget] = useState<AbsenceResponse | null>(null);

  const recordsState = useApi<AttendanceResponse[]>(
    () => api.get<AttendanceResponse[]>('/attendance/me', { params: { from, to } }).then((r) => r.data),
    [from, to],
  );
  // Toutes les absences de l'employé (sans filtre de période) pour qu'une absence
  // injustifiée passée reste toujours visible et justifiable.
  const absencesState = useApi<AbsenceResponse[]>(
    () => api.get<AbsenceResponse[]>('/absences/me').then((r) => r.data),
    [],
  );
  const action = useAction();

  const records = useMemo(() => recordsState.data ?? [], [recordsState.data]);
  const absences = absencesState.data ?? [];
  const today = todayIso();
  const todayRecord = records.find((record) => record.workDate === today) ?? null;

  const summary = useMemo(() => {
    const present = records.filter((r) => r.status === 'PRESENT').length;
    const late = records.filter((r) => r.lateMinutes > 0).length;
    const worked = records.reduce((acc, r) => acc + (r.workedMinutes ?? 0), 0);
    const incomplete = records.filter((r) => r.status === 'INCOMPLETE').length;
    return { present, late, worked, incomplete };
  }, [records]);

  const canCheck = hasPerm('attendance:check');
  const justifiableCount = absences.filter(
    (absence) => absence.type === 'UNJUSTIFIED' && absence.justificationStatus !== 'PENDING',
  ).length;

  const doCheckIn = async () => {
    const result = await action.run(() => api.post<AttendanceResponse>('/attendance/check-in').then((r) => r.data));
    if (result) {
      setSuccess(`Arrivée pointée à ${fmtTime(result.checkInAt)}.`);
      recordsState.reload();
      absencesState.reload();
    }
  };

  const doCheckOut = async () => {
    const result = await action.run(() => api.post<AttendanceResponse>('/attendance/check-out').then((r) => r.data));
    if (result) {
      setSuccess(`Départ pointé à ${fmtTime(result.checkOutAt)}. Temps travaillé : ${fmtDuration(result.workedMinutes)}.`);
      recordsState.reload();
      absencesState.reload();
    }
  };

  const downloadAttachment = async (absence: AbsenceResponse) => {
    if (!absence.justificationAttachmentName) return;
    setDownloadingId(absence.id);
    setDownloadError(null);
    try {
      await downloadAbsenceAttachment(absence.id, absence.justificationAttachmentName);
    } catch (err) {
      setDownloadError(toApiError(err));
    } finally {
      setDownloadingId(null);
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title="Mon pointage"
        subtitle="Pointez votre arrivée et votre départ, et consultez votre historique et vos absences."
      />

      {success && <Alert tone="success">{success}</Alert>}
      {downloadError && <ErrorAlert error={downloadError} />}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Pointage du jour</div>
            <div className="card__subtitle">{fmtWeekdayDate(today)}</div>
          </div>
          {todayRecord && <StatusBadge meta={ATTENDANCE_STATUS[todayRecord.status]} />}
        </div>
        <div className="card__body stack-sm">
          <ErrorAlert error={action.error} />
          {recordsState.error && <ErrorAlert error={recordsState.error} />}
          {todayRecord ? (
            <div className="grid grid-3">
              <div className="stat-card">
                <div className="stat-card__label">Arrivée</div>
                <div className="stat-card__value" style={{ fontSize: '1.5rem' }}>
                  {fmtTime(todayRecord.checkInAt)}
                </div>
                {todayRecord.lateMinutes > 0 && (
                  <div className="stat-card__hint">Retard : {todayRecord.lateMinutes} min</div>
                )}
              </div>
              <div className="stat-card">
                <div className="stat-card__label">Départ</div>
                <div className="stat-card__value" style={{ fontSize: '1.5rem' }}>
                  {fmtTime(todayRecord.checkOutAt)}
                </div>
                {todayRecord.earlyLeaveMinutes > 0 && (
                  <div className="stat-card__hint">Départ anticipé : {todayRecord.earlyLeaveMinutes} min</div>
                )}
              </div>
              <div className="stat-card">
                <div className="stat-card__label">Temps travaillé</div>
                <div className="stat-card__value" style={{ fontSize: '1.5rem' }}>
                  {fmtDuration(todayRecord.workedMinutes)}
                </div>
                {todayRecord.corrected && <div className="stat-card__hint">Pointage corrigé par les RH</div>}
              </div>
            </div>
          ) : (
            <p className="muted" style={{ margin: 0 }}>
              Aucun pointage enregistré aujourd’hui. Cliquez sur « Pointer mon arrivée » à votre prise de poste.
            </p>
          )}
          <div className="row">
            {canCheck && !todayRecord && (
              <button type="button" className="btn btn-primary" onClick={doCheckIn} disabled={action.busy}>
                <Icon name="clock" size={16} />
                {action.busy ? 'Traitement…' : 'Pointer mon arrivée'}
              </button>
            )}
            {canCheck && todayRecord && todayRecord.status === 'OPEN' && (
              <button type="button" className="btn btn-primary" onClick={doCheckOut} disabled={action.busy}>
                <Icon name="clock" size={16} />
                {action.busy ? 'Traitement…' : 'Pointer mon départ'}
              </button>
            )}
            {todayRecord && todayRecord.status !== 'OPEN' && (
              <span className="small muted">
                Journée clôturée. Les oublis de pointage peuvent être corrigés par le service RH sur demande.
              </span>
            )}
            {!canCheck && (
              <span className="small muted">Le pointage n’est pas activé pour votre rôle.</span>
            )}
          </div>
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Historique de pointage</div>
            <div className="card__subtitle">Période du {fmtDate(from)} au {fmtDate(to)}</div>
          </div>
          <div className="row" style={{ flexWrap: 'wrap' }}>
            <label htmlFor="att-from" className="small muted">
              Du
            </label>
            <input
              id="att-from"
              type="date"
              value={from}
              max={to}
              onChange={(event) => setFrom(event.target.value)}
              style={{ width: 150 }}
            />
            <label htmlFor="att-to" className="small muted">
              au
            </label>
            <input
              id="att-to"
              type="date"
              value={to}
              min={from}
              onChange={(event) => setTo(event.target.value)}
              style={{ width: 150 }}
            />
          </div>
        </div>

        {recordsState.loading && !recordsState.data ? (
          <LoadingBlock label="Chargement de votre historique…" />
        ) : recordsState.error ? (
          <div className="card__body">
            <ErrorAlert error={recordsState.error} />
          </div>
        ) : records.length === 0 ? (
          <EmptyState icon="clock" title="Aucun pointage sur la période">
            Modifiez la période ou pointez votre arrivée pour commencer.
          </EmptyState>
        ) : (
          <>
            <div className="card__body" style={{ paddingBottom: 0 }}>
              <div className="grid grid-4">
                <div className="stat-card" style={{ '--stat-accent': '#15803d' } as CSSProperties}>
                  <div className="stat-card__label">Jours présents</div>
                  <div className="stat-card__value">{summary.present}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#b45309' } as CSSProperties}>
                  <div className="stat-card__label">Jours avec retard</div>
                  <div className="stat-card__value">{summary.late}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#b91c1c' } as CSSProperties}>
                  <div className="stat-card__label">Jours incomplets</div>
                  <div className="stat-card__value">{summary.incomplete}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#0f766e' } as CSSProperties}>
                  <div className="stat-card__label">Temps travaillé</div>
                  <div className="stat-card__value" style={{ fontSize: '1.5rem' }}>
                    {fmtDuration(summary.worked)}
                  </div>
                </div>
              </div>
            </div>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Date</th>
                    <th>Arrivée</th>
                    <th>Départ</th>
                    <th>Statut</th>
                    <th className="num">Retard</th>
                    <th className="num">Départ anticipé</th>
                    <th className="num">Temps travaillé</th>
                    <th>Corrigé</th>
                  </tr>
                </thead>
                <tbody>
                  {records.map((record) => (
                    <tr key={record.id}>
                      <td style={{ fontWeight: 600 }}>{fmtDate(record.workDate)}</td>
                      <td>{fmtTime(record.checkInAt)}</td>
                      <td>{fmtTime(record.checkOutAt)}</td>
                      <td>
                        <StatusBadge meta={ATTENDANCE_STATUS[record.status]} />
                      </td>
                      <td className="num">{record.lateMinutes > 0 ? `${record.lateMinutes} min` : '—'}</td>
                      <td className="num">{record.earlyLeaveMinutes > 0 ? `${record.earlyLeaveMinutes} min` : '—'}</td>
                      <td className="num">{fmtDuration(record.workedMinutes)}</td>
                      <td>{record.corrected ? <Badge tone="warning">Corrigé RH</Badge> : <span className="muted">—</span>}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Mes absences</div>
            <div className="card__subtitle">
              Toutes vos absences, justifiées ou injustifiées — vous pouvez justifier une absence injustifiée auprès du
              service RH, quel que soit le mois.
            </div>
          </div>
        </div>
        {justifiableCount > 0 && (
          <div className="card__body" style={{ paddingBottom: 0 }}>
            <Alert tone="info">
              <strong>
                {justifiableCount} absence{justifiableCount > 1 ? 's' : ''} injustifiée{justifiableCount > 1 ? 's' : ''}
              </strong>{' '}
              {justifiableCount > 1 ? 'peuvent être justifiées' : 'peut être justifiée'} : cliquez sur « Justifier » pour
              transmettre un motif au service RH.
            </Alert>
          </div>
        )}
        {absencesState.loading && !absencesState.data ? (
          <LoadingBlock label="Chargement de vos absences…" />
        ) : absencesState.error ? (
          <div className="card__body">
            <ErrorAlert error={absencesState.error} />
          </div>
        ) : absences.length === 0 ? (
          <EmptyState icon="calendarCheck" title="Aucune absence enregistrée" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Période</th>
                  <th>Type</th>
                  <th>Origine</th>
                  <th>Motif</th>
                  <th>Justification</th>
                  <th className="actions">Actions</th>
                </tr>
              </thead>
              <tbody>
                {absences.map((absence) => (
                  <tr key={absence.id}>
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
                    <td className="actions">
                      {absence.type === 'UNJUSTIFIED' && absence.justificationStatus !== 'PENDING' ? (
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => setJustifyTarget(absence)}
                        >
                          {absence.justificationStatus === 'REJECTED' ? 'Soumettre à nouveau' : 'Justifier'}
                        </button>
                      ) : (
                        <span className="small muted">—</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <JustifyAbsenceDialog
        absence={justifyTarget}
        onClose={() => setJustifyTarget(null)}
        onDone={(message) => {
          setJustifyTarget(null);
          setSuccess(message);
          absencesState.reload();
        }}
      />
    </div>
  );
}
