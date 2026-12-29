import { useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  StatusBadge,
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import { fmtDate, fmtDateTime, fmtNumber, LEAVE_STATUS, todayIso } from '../../shared/lib/format';
import type {
  BalanceResponse,
  LeaveRequestResponse,
  LeaveStatus,
  LeaveTypeResponse,
  PageResponse,
} from '../../types/api';
import { LeaveHistoryModal } from './LeaveHistoryModal';

const PAGE_SIZE = 10;
const CURRENT_YEAR = new Date().getFullYear();

const STATUS_FILTERS: { value: string; label: string }[] = [
  { value: '', label: 'Tous les statuts' },
  { value: 'PENDING_MANAGER', label: 'En attente manager' },
  { value: 'PENDING_HR', label: 'En attente RH' },
  { value: 'APPROVED', label: 'Approuvées' },
  { value: 'REJECTED_BY_MANAGER', label: 'Refusées par le manager' },
  { value: 'REJECTED_BY_HR', label: 'Refusées par les RH' },
  { value: 'CANCELLED', label: 'Annulées' },
];

function workingDaysPreview(start: string, end: string): number | null {
  if (!start || !end) return null;
  const s = new Date(`${start}T00:00:00`);
  const e = new Date(`${end}T00:00:00`);
  if (Number.isNaN(s.getTime()) || Number.isNaN(e.getTime()) || e < s) return null;
  let count = 0;
  const cursor = new Date(s);
  while (cursor <= e) {
    const day = cursor.getDay();
    if (day !== 0 && day !== 6) count += 1;
    cursor.setDate(cursor.getDate() + 1);
  }
  return count;
}

function NewLeaveModal({
  open,
  types,
  isHr,
  onClose,
  onCreated,
}: {
  open: boolean;
  types: LeaveTypeResponse[];
  isHr: boolean;
  onClose: () => void;
  onCreated: () => void;
}) {
  const [leaveTypeId, setLeaveTypeId] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const selectedType = types.find((t) => String(t.id) === leaveTypeId);
  const preview = workingDaysPreview(startDate, endDate);
  const invalidDates = touched && startDate && endDate && endDate < startDate;
  const canSubmit = Boolean(leaveTypeId && startDate && endDate && endDate >= startDate);

  const reset = () => {
    setLeaveTypeId('');
    setStartDate('');
    setEndDate('');
    setReason('');
    setError(null);
    setTouched(false);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!canSubmit) return;
    if (selectedType?.requiresJustification && reason.trim().length === 0) {
      setError({ status: 400, message: 'Un justificatif (motif) est obligatoire pour ce type de congé.', fieldErrors: {} });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.post('/leave-requests', {
        leaveTypeId: Number(leaveTypeId),
        startDate,
        endDate,
        reason: reason.trim() || null,
      });
      reset();
      onCreated();
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      title="Nouvelle demande de congé"
      onClose={() => {
        reset();
        onClose();
      }}
      footer={
        <>
          <button
            type="button"
            className="btn btn-secondary"
            onClick={() => {
              reset();
              onClose();
            }}
            disabled={busy}
          >
            Annuler
          </button>
          <button type="submit" form="new-leave-form" className="btn btn-primary" disabled={busy || !canSubmit}>
            {busy ? 'Envoi…' : 'Soumettre la demande'}
          </button>
        </>
      }
    >
      <form id="new-leave-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="field">
          <label htmlFor="leave-type">Type de congé *</label>
          <select
            id="leave-type"
            value={leaveTypeId}
            onChange={(event) => setLeaveTypeId(event.target.value)}
            required
          >
            <option value="">— Choisir un type —</option>
            {types.map((type) => (
              <option key={type.id} value={type.id}>
                {type.name}
              </option>
            ))}
          </select>
          {selectedType && (
            <span className="field__hint">
              {selectedType.description ? `${selectedType.description} · ` : ''}
              {selectedType.deductsBalance ? 'Décompté du solde' : 'Non décompté du solde'}
              {selectedType.requiresJustification ? ' · Justificatif obligatoire' : ''}
            </span>
          )}
        </div>
        <div className="form-grid">
          <div className="field">
            <label htmlFor="leave-start">Date de début *</label>
            <input
              id="leave-start"
              type="date"
              value={startDate}
              onChange={(event) => setStartDate(event.target.value)}
              required
            />
          </div>
          <div className="field">
            <label htmlFor="leave-end">Date de fin *</label>
            <input
              id="leave-end"
              type="date"
              value={endDate}
              min={startDate || undefined}
              onChange={(event) => setEndDate(event.target.value)}
              required
            />
          </div>
        </div>
        {invalidDates && <span className="field__error">La date de fin doit être postérieure ou égale à la date de début.</span>}
        {preview != null && (
          <Alert tone="info">
            Estimation : <strong>{preview} jour(s) ouvré(s)</strong> (lundi–vendredi). Le décompte définitif est calculé par
            le serveur en excluant les jours fériés.
          </Alert>
        )}
        <div className="field">
          <label htmlFor="leave-reason">
            Motif {selectedType?.requiresJustification ? '*' : '(facultatif)'}
          </label>
          <textarea
            id="leave-reason"
            value={reason}
            maxLength={500}
            placeholder="Précisez le motif de votre demande si nécessaire…"
            onChange={(event) => setReason(event.target.value)}
          />
        </div>
        <p className="small muted" style={{ margin: 0 }}>
          {isHr
            ? 'En tant que responsable RH, votre demande est transmise directement à l’administrateur pour validation ou refus. Le solde est débité uniquement à l’approbation.'
            : 'Votre demande sera transmise à votre manager pour avis, puis validée définitivement par le service RH. Le solde est débité uniquement à la validation RH finale.'}
        </p>
      </form>
    </Modal>
  );
}

export function MyLeavePage() {
  const { hasPerm, user } = useAuth();
  const isHr = user?.roleCode === 'HR_MANAGER';
  const [year, setYear] = useState(CURRENT_YEAR);
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [newOpen, setNewOpen] = useState(false);
  const [historyId, setHistoryId] = useState<number | null>(null);
  const [cancelTarget, setCancelTarget] = useState<LeaveRequestResponse | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  const balancesState = useApi<BalanceResponse[]>(
    () => api.get<BalanceResponse[]>('/leave-balances/me', { params: { year } }).then((r) => r.data),
    [year],
  );
  const typesState = useApi<LeaveTypeResponse[]>(
    () => api.get<LeaveTypeResponse[]>('/leave-types', { params: { activeOnly: true } }).then((r) => r.data),
    [],
  );
  const requestsState = useApi<PageResponse<LeaveRequestResponse>>(
    () =>
      api
        .get<PageResponse<LeaveRequestResponse>>('/leave-requests/me', {
          params: { page, size: PAGE_SIZE, status: status || undefined },
        })
        .then((r) => r.data),
    [page, status],
  );
  const cancelAction = useAction();

  const types = useMemo(() => typesState.data ?? [], [typesState.data]);
  const balances = balancesState.data ?? [];
  const requests = requestsState.data;

  const reloadAll = () => {
    balancesState.reload();
    requestsState.reload();
  };

  const canSubmit = hasPerm('leave:submit');
  const canCancel = hasPerm('leave:cancel:self');

  const confirmCancel = async (reason: string) => {
    if (!cancelTarget) return;
    const result = await cancelAction.run(() =>
      api.post<LeaveRequestResponse>(`/leave-requests/${cancelTarget.id}/cancel`, { reason: reason || null }).then((r) => r.data),
    );
    if (result) {
      setCancelTarget(null);
      setSuccess(
        result.status === 'CANCELLED'
          ? 'Votre demande de congé a été annulée.'
          : 'Votre demande de congé a été mise à jour.',
      );
      reloadAll();
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title="Mes congés"
        subtitle="Consultez vos soldes, soumettez vos demandes et suivez leur validation."
        actions={
          canSubmit ? (
            <button type="button" className="btn btn-primary" onClick={() => setNewOpen(true)}>
              ＋ Nouvelle demande
            </button>
          ) : undefined
        }
      />

      {success && <Alert tone="success">{success}</Alert>}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Mes soldes de congés</div>
            <div className="card__subtitle">Année {year}</div>
          </div>
          <div className="row">
            <label htmlFor="balance-year" className="small muted">
              Année
            </label>
            <select
              id="balance-year"
              style={{ width: 110 }}
              value={year}
              onChange={(event) => setYear(Number(event.target.value))}
            >
              {[CURRENT_YEAR + 1, CURRENT_YEAR, CURRENT_YEAR - 1, CURRENT_YEAR - 2].map((y) => (
                <option key={y} value={y}>
                  {y}
                </option>
              ))}
            </select>
          </div>
        </div>
        <div className="card__body">
          {balancesState.loading && !balancesState.data ? (
            <LoadingBlock label="Chargement des soldes…" />
          ) : balancesState.error ? (
            <ErrorAlert error={balancesState.error} />
          ) : balances.length === 0 ? (
            <EmptyState icon="calendar" title="Aucun solde pour cette année">
              Vos soldes sont initialisés par le service RH (ou automatiquement lors de la création de votre compte).
            </EmptyState>
          ) : (
            <div className="grid grid-3">
              {balances.map((balance) => {
                const total = Number(balance.entitledDays) + Number(balance.carriedOverDays);
                const used = Number(balance.usedDays);
                const remaining = Number(balance.remainingDays);
                const pct = total > 0 ? Math.min(100, Math.max(0, (remaining / total) * 100)) : 0;
                return (
                  <div key={balance.id} className="card" style={{ boxShadow: 'none' }}>
                    <div className="card__body stack-sm">
                      <div className="row-between">
                        <strong>{balance.leaveTypeName}</strong>
                        <span className="badge">{balance.leaveTypeCode}</span>
                      </div>
                      {balance.deductsBalance ? (
                        <>
                          <div style={{ fontSize: '1.6rem', fontWeight: 800, lineHeight: 1.1 }}>
                            {fmtNumber(remaining)} <span className="small muted">jour(s) restant(s)</span>
                          </div>
                          <div className="progress">
                            <div
                              className={`progress__bar ${pct > 50 ? 'success' : pct > 20 ? 'warning' : 'danger'}`}
                              style={{ width: `${pct}%` }}
                            />
                          </div>
                          <div className="small muted">
                            Droit acquis : {fmtNumber(balance.entitledDays)} · Report : {fmtNumber(balance.carriedOverDays)} ·
                            Utilisés : {fmtNumber(used)}
                          </div>
                        </>
                      ) : (
                        <div className="small muted">Ce type de congé n’est pas décompté de votre solde.</div>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Mes demandes de congé</div>
            <div className="card__subtitle">Historique complet, du plus récent au plus ancien</div>
          </div>
          <div className="row">
            <label htmlFor="leave-status-filter" className="small muted">
              Statut
            </label>
            <select
              id="leave-status-filter"
              value={status}
              style={{ width: 220 }}
              onChange={(event) => {
                setStatus(event.target.value);
                setPage(0);
              }}
            >
              {STATUS_FILTERS.map((filter) => (
                <option key={filter.value} value={filter.value}>
                  {filter.value === 'PENDING_HR' && isHr ? 'En attente administrateur' : filter.label}
                </option>
              ))}
            </select>
          </div>
        </div>
        {requestsState.loading && !requests ? (
          <LoadingBlock label="Chargement de vos demandes…" />
        ) : requestsState.error ? (
          <div className="card__body">
            <ErrorAlert error={requestsState.error} />
          </div>
        ) : !requests || requests.content.length === 0 ? (
          <EmptyState icon="calendar" title="Aucune demande de congé">
            {canSubmit ? 'Cliquez sur « Nouvelle demande » pour soumettre votre premier congé.' : 'Aucune demande à afficher.'}
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Type</th>
                    <th>Période</th>
                    <th className="num">Jours ouvrés</th>
                    <th>Statut</th>
                    <th>Soumise le</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {requests.content.map((request) => {
                    const cancellable =
                      canCancel && ['PENDING_MANAGER', 'PENDING_HR', 'APPROVED'].includes(request.status);
                    return (
                      <tr key={request.id}>
                        <td>
                          <div style={{ fontWeight: 600 }}>{request.leaveTypeName}</div>
                          {request.reason && <div className="small muted">{request.reason}</div>}
                        </td>
                        <td>
                          {fmtDate(request.startDate)} → {fmtDate(request.endDate)}
                        </td>
                        <td className="num">{fmtNumber(request.workingDays)}</td>
                        <td>
                          <StatusBadge
                            meta={
                              isHr && request.status === 'PENDING_HR'
                                ? { label: 'En attente administrateur', tone: 'info' }
                                : LEAVE_STATUS[request.status as LeaveStatus]
                            }
                          />
                          {request.status === 'REJECTED_BY_MANAGER' && request.managerComment && (
                            <div className="small muted">{request.managerComment}</div>
                          )}
                          {request.status === 'REJECTED_BY_HR' && request.hrComment && (
                            <div className="small muted">{request.hrComment}</div>
                          )}
                        </td>
                        <td>{fmtDateTime(request.createdAt)}</td>
                        <td className="actions">
                          <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm"
                              onClick={() => setHistoryId(request.id)}
                            >
                              Historique
                            </button>
                            {cancellable && (
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() => {
                                  cancelAction.setError(null);
                                  setCancelTarget(request);
                                }}
                              >
                                Annuler
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
            <div style={{ padding: '0 18px 14px' }}>
              <Pagination
                page={requests.page}
                size={requests.size}
                totalElements={requests.totalElements}
                totalPages={requests.totalPages}
                onChange={setPage}
              />
            </div>
          </>
        )}
      </div>

      <NewLeaveModal
        open={newOpen}
        types={types}
        isHr={isHr}
        onClose={() => setNewOpen(false)}
        onCreated={() => {
          setNewOpen(false);
          setSuccess(
            isHr
              ? 'Votre demande de congé a été soumise et transmise à l’administrateur.'
              : 'Votre demande de congé a été soumise et transmise à votre manager.',
          );
          setPage(0);
          reloadAll();
        }}
      />

      <ConfirmDialog
        open={cancelTarget != null}
        title="Annuler la demande de congé"
        message={
          cancelTarget ? (
            <>
              Souhaitez-vous vraiment annuler votre demande de <strong>{cancelTarget.leaveTypeName}</strong> du{' '}
              {fmtDate(cancelTarget.startDate)} au {fmtDate(cancelTarget.endDate)} ?
              {cancelTarget.status === 'APPROVED' && (
                <div className="small muted" style={{ marginTop: 6 }}>
                  Si le congé n’a pas encore commencé, les jours seront recrédités sur votre solde. Passé la date de début,
                  l’annulation sera refusée.
                </div>
              )}
            </>
          ) : null
        }
        confirmLabel="Annuler la demande"
        cancelLabel="Retour"
        tone="danger"
        withReason
        reasonLabel="Motif d’annulation"
        reasonPlaceholder="Facultatif — précisez pourquoi vous annulez cette demande…"
        busy={cancelAction.busy}
        error={cancelAction.error}
        onClose={() => {
          if (!cancelAction.busy) setCancelTarget(null);
        }}
        onConfirm={confirmCancel}
      />

      <LeaveHistoryModal requestId={historyId} onClose={() => setHistoryId(null)} />

      <div className="small muted">
        Aujourd’hui : {fmtDate(todayIso())}. Les demandes sont décomptées en jours ouvrés (lundi à vendredi), hors jours
        fériés.
      </div>
    </div>
  );
}
