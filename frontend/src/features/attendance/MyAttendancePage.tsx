import { useMemo, useState, type CSSProperties } from 'react';
import { api } from '../../shared/api/client';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon } from '../../shared/components/Icon';
import {
  Alert,
  Badge,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
  StatusBadge,
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import {
  ABSENCE_TYPE,
  ATTENDANCE_STATUS,
  firstDayOfMonthIso,
  fmtDate,
  fmtDuration,
  fmtTime,
  fmtWeekdayDate,
  todayIso,
} from '../../shared/lib/format';
import type { AbsenceResponse, AttendanceResponse } from '../../types/api';

export function MyAttendancePage() {
  const { hasPerm } = useAuth();
  const [from, setFrom] = useState(firstDayOfMonthIso());
  const [to, setTo] = useState(todayIso());
  const [success, setSuccess] = useState<string | null>(null);

  const recordsState = useApi<AttendanceResponse[]>(
    () => api.get<AttendanceResponse[]>('/attendance/me', { params: { from, to } }).then((r) => r.data),
    [from, to],
  );
  const absencesState = useApi<AbsenceResponse[]>(
    () => api.get<AbsenceResponse[]>('/absences/me', { params: { from, to } }).then((r) => r.data),
    [from, to],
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

  return (
    <div className="stack">
      <PageHeader
        title="Mon pointage"
        subtitle="Pointez votre arrivée et votre départ, et consultez votre historique et vos absences."
      />

      {success && <Alert tone="success">{success}</Alert>}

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
                <div className="stat-card" style={{ '--stat-accent': '#22c55e' } as CSSProperties}>
                  <div className="stat-card__label">Jours présents</div>
                  <div className="stat-card__value">{summary.present}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#f59e0b' } as CSSProperties}>
                  <div className="stat-card__label">Jours avec retard</div>
                  <div className="stat-card__value">{summary.late}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#ef4444' } as CSSProperties}>
                  <div className="stat-card__label">Jours incomplets</div>
                  <div className="stat-card__value">{summary.incomplete}</div>
                </div>
                <div className="stat-card" style={{ '--stat-accent': '#4f46e5' } as CSSProperties}>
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
            <div className="card__subtitle">Absences justifiées ou injustifiées enregistrées sur la période</div>
          </div>
        </div>
        {absencesState.loading && !absencesState.data ? (
          <LoadingBlock label="Chargement de vos absences…" />
        ) : absencesState.error ? (
          <div className="card__body">
            <ErrorAlert error={absencesState.error} />
          </div>
        ) : absences.length === 0 ? (
          <EmptyState icon="calendarCheck" title="Aucune absence enregistrée sur la période" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Période</th>
                  <th>Type</th>
                  <th>Origine</th>
                  <th>Motif</th>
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
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
