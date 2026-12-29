import { useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  StatusBadge,
  Tabs,
  type TabItem,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { fmtDate, fmtDateTime, fmtNumber, LEAVE_STATUS, type StatusMeta } from '../../shared/lib/format';
import type {
  BalanceResponse,
  DepartmentResponse,
  LeaveRequestResponse,
  LeaveStatus,
  LeaveTypeResponse,
  PageResponse,
} from '../../types/api';
import { LeaveHistoryModal } from './LeaveHistoryModal';

const PAGE_SIZE = 10;
const CURRENT_YEAR = new Date().getFullYear();

type TabId = 'manager' | 'hr' | 'balances' | 'types';

const STATUS_FILTERS: { value: string; label: string }[] = [
  { value: 'PENDING_MANAGER', label: 'En attente manager' },
  { value: 'PENDING_HR', label: 'En attente RH' },
  { value: 'APPROVED', label: 'Approuvées' },
  { value: 'REJECTED_BY_MANAGER', label: 'Refusées par le manager' },
  { value: 'REJECTED_BY_HR', label: 'Refusées par les RH' },
  { value: 'CANCELLED', label: 'Annulées' },
  { value: '', label: 'Tous les statuts' },
];

// Statut affiché : une demande RH en attente de validation finale est traitée par l'administrateur.
function requestStatusMeta(request: LeaveRequestResponse, isAdmin: boolean, isOwn: boolean): StatusMeta {
  if (request.status === 'PENDING_HR' && (isAdmin || isOwn)) {
    return { label: 'En attente administrateur', tone: 'info' };
  }
  return LEAVE_STATUS[request.status];
}

/* ============================================================
   Dialogue de décision (validation / refus)
   ============================================================ */

function DecisionDialog({
  target,
  mode,
  level,
  statusMeta,
  onClose,
  onDone,
}: {
  target: LeaveRequestResponse | null;
  mode: 'approve' | 'reject';
  level: 'manager' | 'hr';
  statusMeta: StatusMeta;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const approve = mode === 'approve';
  const commentMissing = !approve && comment.trim().length === 0;

  const close = () => {
    if (busy) return;
    setComment('');
    setError(null);
    setTouched(false);
    onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!target) return;
    if (commentMissing) return;
    setBusy(true);
    setError(null);
    try {
      await api.post(`/leave-requests/${target.id}/${level === 'manager' ? 'manager-decision' : 'hr-decision'}`, {
        approved: approve,
        comment: comment.trim() || null,
      });
      setComment('');
      setTouched(false);
      onDone(
        level === 'manager'
          ? approve
            ? 'Demande validée et transmise au service RH pour validation finale.'
            : 'Demande refusée. L’employé a été notifié.'
          : approve
            ? 'Demande approuvée. Les jours sont débités du solde de l’employé.'
            : 'Demande refusée. L’employé a été notifié.',
      );
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={approve ? 'Valider la demande de congé' : 'Refuser la demande de congé'}
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button
            type="submit"
            form="decision-form"
            className={approve ? 'btn btn-success' : 'btn btn-danger'}
            disabled={busy}
          >
            {busy ? 'Traitement…' : approve ? 'Confirmer la validation' : 'Confirmer le refus'}
          </button>
        </>
      }
    >
      {target && (
        <form id="decision-form" onSubmit={submit} className="stack-sm" noValidate>
          <ErrorAlert error={error} />
          <div className="card" style={{ boxShadow: 'none' }}>
            <div className="card__body">
              <dl className="kv">
                <dt>Employé</dt>
                <dd>{target.employeeName}</dd>
                <dt>Type de congé</dt>
                <dd>{target.leaveTypeName}</dd>
                <dt>Période</dt>
                <dd>
                  du {fmtDate(target.startDate)} au {fmtDate(target.endDate)} ({fmtNumber(target.workingDays)} jour(s) ouvré(s))
                </dd>
                {target.reason && (
                  <>
                    <dt>Motif</dt>
                    <dd>{target.reason}</dd>
                  </>
                )}
                <dt>Statut</dt>
                <dd>
                  <StatusBadge meta={statusMeta} />
                </dd>
              </dl>
            </div>
          </div>
          {approve && level === 'hr' && target.leaveTypeCode === 'ANNUAL' && (
            <Alert tone="info">
              La validation RH est définitive : les jours seront débités du solde annuel de l’employé.
            </Alert>
          )}
          <div className="field">
            <label htmlFor="decision-comment">
              Commentaire {approve ? '(facultatif)' : '*'}
            </label>
            <textarea
              id="decision-comment"
              value={comment}
              maxLength={500}
              placeholder={approve ? 'Commentaire à l’attention de l’employé (facultatif)…' : 'Indiquez le motif du refus…'}
              onChange={(event) => setComment(event.target.value)}
            />
            {touched && commentMissing && <span className="field__error">Le motif du refus est obligatoire.</span>}
          </div>
        </form>
      )}
    </Modal>
  );
}

/* ============================================================
   Tableau des demandes (onglets manager / RH)
   ============================================================ */

function RequestsPanel({ level }: { level: 'manager' | 'hr' }) {
  const { user } = useAuth();
  const isAdmin = user?.roleCode === 'ADMIN';
  const defaultStatus = level === 'manager' ? 'PENDING_MANAGER' : 'PENDING_HR';
  const [status, setStatus] = useState(defaultStatus);
  const [page, setPage] = useState(0);
  const [success, setSuccess] = useState<string | null>(null);
  const [historyId, setHistoryId] = useState<number | null>(null);
  const [decision, setDecision] = useState<{ target: LeaveRequestResponse; mode: 'approve' | 'reject' } | null>(null);

  const state = useApi<PageResponse<LeaveRequestResponse>>(
    () =>
      api
        .get<PageResponse<LeaveRequestResponse>>(level === 'manager' ? '/leave-requests/team' : '/leave-requests', {
          params: { page, size: PAGE_SIZE, status: status || undefined },
        })
        .then((r) => r.data),
    [level, page, status],
  );

  const isOwnRequest = (request: LeaveRequestResponse) =>
    user?.employeeId != null && request.employeeId === user.employeeId;

  const canDecide = (request: LeaveRequestResponse) => {
    if (isOwnRequest(request)) return false;
    if (level === 'manager') return request.status === 'PENDING_MANAGER';
    return request.status === 'PENDING_HR';
  };

  return (
    <div className="stack">
      {success && <Alert tone="success">{success}</Alert>}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">
              {level === 'manager'
                ? 'Demandes de mon équipe'
                : isAdmin
                  ? 'Demandes de congé des responsables RH'
                  : 'Demandes de congé (validation finale RH)'}
            </div>
            <div className="card__subtitle">
              {level === 'manager'
                ? 'Donnez votre avis sur les demandes de vos collaborateurs. Une demande validée passe en validation RH.'
                : isAdmin
                  ? 'Validez ou refusez les demandes de congé des responsables RH. L’approbation débite le solde si le type de congé est décompté.'
                  : 'Approuvez ou refusez les demandes validées par leur manager. L’approbation débite le solde. Les demandes des responsables RH sont validées par l’administrateur.'}
            </div>
          </div>
          <div className="row">
            <label htmlFor={`status-${level}`} className="small muted">
              Statut
            </label>
            <select
              id={`status-${level}`}
              value={status}
              style={{ width: 220 }}
              onChange={(event) => {
                setStatus(event.target.value);
                setPage(0);
              }}
            >
              {STATUS_FILTERS.map((filter) => (
                <option key={filter.value} value={filter.value}>
                  {filter.value === 'PENDING_HR' && isAdmin ? 'En attente administrateur' : filter.label}
                </option>
              ))}
            </select>
          </div>
        </div>

        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des demandes…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !state.data || state.data.content.length === 0 ? (
          <EmptyState icon="clipboardCheck" title="Aucune demande à traiter">
            {status === defaultStatus
              ? 'Toutes les demandes de cette catégorie ont été traitées.'
              : 'Aucune demande ne correspond à ce filtre.'}
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Employé</th>
                    <th>Type</th>
                    <th>Période</th>
                    <th className="num">Jours</th>
                    <th>Statut</th>
                    <th>Commentaires</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {state.data.content.map((request) => (
                    <tr key={request.id}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{request.employeeName}</div>
                        {request.managerName && <div className="small muted">Manager : {request.managerName}</div>}
                      </td>
                      <td>
                        <div>{request.leaveTypeName}</div>
                        {request.reason && <div className="small muted">{request.reason}</div>}
                      </td>
                      <td>
                        {fmtDate(request.startDate)} → {fmtDate(request.endDate)}
                        <div className="small muted">Soumise le {fmtDateTime(request.createdAt)}</div>
                      </td>
                      <td className="num">{fmtNumber(request.workingDays)}</td>
                      <td>
                        <StatusBadge meta={requestStatusMeta(request, isAdmin, isOwnRequest(request))} />
                      </td>
                      <td style={{ maxWidth: 240 }}>
                        {request.managerComment && (
                          <div className="small">
                            <strong>Manager :</strong> {request.managerComment}
                          </div>
                        )}
                        {request.hrComment && (
                          <div className="small">
                            <strong>RH :</strong> {request.hrComment}
                          </div>
                        )}
                        {!request.managerComment && !request.hrComment && <span className="small muted">—</span>}
                      </td>
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          {canDecide(request) && (
                            <>
                              <button
                                type="button"
                                className="btn btn-success btn-sm"
                                onClick={() => setDecision({ target: request, mode: 'approve' })}
                              >
                                Valider
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() => setDecision({ target: request, mode: 'reject' })}
                              >
                                Refuser
                              </button>
                            </>
                          )}
                          {level === 'hr' && !isAdmin && request.status === 'PENDING_HR' && isOwnRequest(request) && (
                            <span className="small muted">En attente de l’administrateur</span>
                          )}
                          <button
                            type="button"
                            className="btn btn-ghost btn-sm"
                            onClick={() => setHistoryId(request.id)}
                          >
                            Historique
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div style={{ padding: '0 18px 14px' }}>
              <Pagination
                page={state.data.page}
                size={state.data.size}
                totalElements={state.data.totalElements}
                totalPages={state.data.totalPages}
                onChange={setPage}
              />
            </div>
          </>
        )}
      </div>

      <DecisionDialog
        target={decision?.target ?? null}
        mode={decision?.mode ?? 'approve'}
        level={level}
        statusMeta={
          decision
            ? requestStatusMeta(decision.target, isAdmin, isOwnRequest(decision.target))
            : LEAVE_STATUS.PENDING_HR
        }
        onClose={() => setDecision(null)}
        onDone={(message) => {
          setDecision(null);
          setSuccess(message);
          state.reload();
        }}
      />
      <LeaveHistoryModal requestId={historyId} onClose={() => setHistoryId(null)} />
    </div>
  );
}

/* ============================================================
   Soldes (leave:manage)
   ============================================================ */

function BalanceDialog({
  target,
  onClose,
  onDone,
}: {
  target: { balance: BalanceResponse } | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const balance = target?.balance ?? null;
  const [entitledDays, setEntitledDays] = useState('');
  const [carriedOverDays, setCarriedOverDays] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);
  const [loadedId, setLoadedId] = useState<number | null>(null);

  if (balance && loadedId !== balance.id) {
    setLoadedId(balance.id);
    setEntitledDays(String(Number(balance.entitledDays)));
    setCarriedOverDays(String(Number(balance.carriedOverDays)));
    setReason('');
    setError(null);
    setTouched(false);
  }
  if (!balance && loadedId !== null) {
    setLoadedId(null);
  }

  const close = () => {
    if (busy) return;
    onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!balance) return;
    setTouched(true);
    const entitled = Number(entitledDays);
    const carried = Number(carriedOverDays);
    if (Number.isNaN(entitled) || entitled < 0 || Number.isNaN(carried) || carried < 0 || reason.trim().length === 0) {
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await api.put(`/leave-balances/${balance.id}`, {
        entitledDays: entitled,
        carriedOverDays: carried,
        reason: reason.trim(),
      });
      onDone(`Le solde de ${balance.employeeName} (${balance.leaveTypeName}) a été mis à jour.`);
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={balance != null}
      title="Ajuster le solde de congé"
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="balance-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : 'Enregistrer l’ajustement'}
          </button>
        </>
      }
    >
      {balance && (
        <form id="balance-form" onSubmit={submit} className="stack-sm" noValidate>
          <ErrorAlert error={error} />
          <div className="card" style={{ boxShadow: 'none' }}>
            <div className="card__body">
              <dl className="kv">
                <dt>Employé</dt>
                <dd>{balance.employeeName}</dd>
                <dt>Type de congé</dt>
                <dd>
                  {balance.leaveTypeName} ({balance.leaveTypeCode})
                </dd>
                <dt>Année</dt>
                <dd>{balance.year}</dd>
                <dt>Déjà utilisé</dt>
                <dd>{fmtNumber(balance.usedDays)} jour(s)</dd>
              </dl>
            </div>
          </div>
          <div className="form-grid">
            <div className="field">
              <label htmlFor="balance-entitled">Droit acquis (jours) *</label>
              <input
                id="balance-entitled"
                type="number"
                min={0}
                step="0.5"
                value={entitledDays}
                onChange={(event) => setEntitledDays(event.target.value)}
                required
              />
            </div>
            <div className="field">
              <label htmlFor="balance-carried">Report (jours) *</label>
              <input
                id="balance-carried"
                type="number"
                min={0}
                step="0.5"
                value={carriedOverDays}
                onChange={(event) => setCarriedOverDays(event.target.value)}
                required
              />
            </div>
          </div>
          {Number(entitledDays) + Number(carriedOverDays) < Number(balance.usedDays) && (
            <Alert tone="warning">
              Le nouveau total ({fmtNumber(Number(entitledDays) + Number(carriedOverDays))}) serait inférieur aux jours déjà
              utilisés ({fmtNumber(balance.usedDays)}). Le solde restant serait négatif.
            </Alert>
          )}
          <div className="field">
            <label htmlFor="balance-reason">Motif de l’ajustement *</label>
            <textarea
              id="balance-reason"
              value={reason}
              maxLength={500}
              placeholder="Ex. : régularisation annuelle, report exceptionnel, correction d’ancienneté…"
              onChange={(event) => setReason(event.target.value)}
            />
            {touched && reason.trim().length === 0 && <span className="field__error">Le motif est obligatoire.</span>}
          </div>
        </form>
      )}
    </Modal>
  );
}

function BalancesPanel() {
  const [year, setYear] = useState(CURRENT_YEAR);
  const [departmentId, setDepartmentId] = useState('');
  const [search, setSearch] = useState('');
  const [success, setSuccess] = useState<string | null>(null);
  const [editing, setEditing] = useState<{ balance: BalanceResponse } | null>(null);

  const departmentsState = useApi<DepartmentResponse[]>(
    () => api.get<DepartmentResponse[]>('/departments', { params: { activeOnly: true } }).then((r) => r.data),
    [],
  );
  const state = useApi<BalanceResponse[]>(
    () =>
      api
        .get<BalanceResponse[]>('/leave-balances', {
          params: { year, departmentId: departmentId || undefined },
        })
        .then((r) => r.data),
    [year, departmentId],
  );

  const filtered = useMemo(() => {
    const rows = state.data ?? [];
    const term = search.trim().toLowerCase();
    if (!term) return rows;
    return rows.filter(
      (row) =>
        row.employeeName.toLowerCase().includes(term) ||
        row.leaveTypeName.toLowerCase().includes(term) ||
        row.leaveTypeCode.toLowerCase().includes(term),
    );
  }, [state.data, search]);

  return (
    <div className="stack">
      {success && <Alert tone="success">{success}</Alert>}
      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Soldes de congés des employés</div>
            <div className="card__subtitle">Initialisés automatiquement (droit annuel du type de congé) puis ajustables.</div>
          </div>
          <div className="row" style={{ flexWrap: 'wrap' }}>
            <input
              type="search"
              placeholder="Rechercher un employé ou un type…"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              style={{ width: 230 }}
              aria-label="Rechercher un solde"
            />
            <select
              aria-label="Département"
              value={departmentId}
              onChange={(event) => setDepartmentId(event.target.value)}
              style={{ width: 190 }}
            >
              <option value="">Tous les départements</option>
              {(departmentsState.data ?? []).map((dept) => (
                <option key={dept.id} value={dept.id}>
                  {dept.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Année"
              value={year}
              onChange={(event) => setYear(Number(event.target.value))}
              style={{ width: 110 }}
            >
              {[CURRENT_YEAR + 1, CURRENT_YEAR, CURRENT_YEAR - 1, CURRENT_YEAR - 2].map((y) => (
                <option key={y} value={y}>
                  {y}
                </option>
              ))}
            </select>
          </div>
        </div>
        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des soldes…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : filtered.length === 0 ? (
          <EmptyState icon="calendar" title="Aucun solde trouvé">
            Modifiez les filtres ou vérifiez que des employés actifs existent pour cette année.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Employé</th>
                  <th>Type de congé</th>
                  <th>Année</th>
                  <th className="num">Droit acquis</th>
                  <th className="num">Report</th>
                  <th className="num">Utilisés</th>
                  <th className="num">Restants</th>
                  <th className="actions">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((balance) => (
                  <tr key={balance.id}>
                    <td style={{ fontWeight: 600 }}>{balance.employeeName}</td>
                    <td>
                      {balance.leaveTypeName} <span className="small muted">({balance.leaveTypeCode})</span>
                    </td>
                    <td>{balance.year}</td>
                    <td className="num">{fmtNumber(balance.entitledDays)}</td>
                    <td className="num">{fmtNumber(balance.carriedOverDays)}</td>
                    <td className="num">{fmtNumber(balance.usedDays)}</td>
                    <td className="num">
                      <strong>{fmtNumber(balance.remainingDays)}</strong>
                    </td>
                    <td className="actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => setEditing({ balance })}
                      >
                        Ajuster
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <BalanceDialog
        target={editing}
        onClose={() => setEditing(null)}
        onDone={(message) => {
          setEditing(null);
          setSuccess(message);
          state.reload();
        }}
      />
    </div>
  );
}

/* ============================================================
   Types de congés (leave:manage)
   ============================================================ */

interface LeaveTypeForm {
  code: string;
  name: string;
  description: string;
  paid: boolean;
  deductsBalance: boolean;
  requiresJustification: boolean;
  defaultAnnualEntitlement: string;
  active: boolean;
}

function LeaveTypeDialog({
  target,
  onClose,
  onDone,
}: {
  target: { type: LeaveTypeResponse | null } | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const editing = target?.type ?? null;
  const [form, setForm] = useState<LeaveTypeForm>({
    code: '',
    name: '',
    description: '',
    paid: true,
    deductsBalance: false,
    requiresJustification: false,
    defaultAnnualEntitlement: '0',
    active: true,
  });
  const [loadedKey, setLoadedKey] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);

  const key = target ? (editing ? `edit-${editing.id}` : 'create') : null;
  if (key && loadedKey !== key) {
    setLoadedKey(key);
    setForm(
      editing
        ? {
            code: editing.code,
            name: editing.name,
            description: editing.description ?? '',
            paid: editing.paid,
            deductsBalance: editing.deductsBalance,
            requiresJustification: editing.requiresJustification,
            defaultAnnualEntitlement: String(Number(editing.defaultAnnualEntitlement)),
            active: editing.active,
          }
        : {
            code: '',
            name: '',
            description: '',
            paid: true,
            deductsBalance: false,
            requiresJustification: false,
            defaultAnnualEntitlement: '0',
            active: true,
          },
    );
    setError(null);
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    const payload = {
      code: form.code.trim().toUpperCase(),
      name: form.name.trim(),
      description: form.description.trim() || null,
      paid: form.paid,
      deductsBalance: form.deductsBalance,
      requiresJustification: form.requiresJustification,
      defaultAnnualEntitlement: Number(form.defaultAnnualEntitlement) || 0,
      active: form.active,
    };
    if (!payload.code || !payload.name) {
      setError({ status: 400, message: 'Le code et le nom sont obligatoires.', fieldErrors: {} });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      if (editing) {
        await api.patch(`/leave-types/${editing.id}`, payload);
      } else {
        await api.post('/leave-types', payload);
      }
      onDone(editing ? 'Type de congé mis à jour.' : 'Type de congé créé.');
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={editing ? `Modifier le type de congé « ${editing.name} »` : 'Nouveau type de congé'}
      onClose={() => {
        if (!busy) onClose();
      }}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="leave-type-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Créer le type'}
          </button>
        </>
      }
    >
      <form id="leave-type-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="form-grid">
          <div className="field">
            <label htmlFor="lt-code">Code *</label>
            <input
              id="lt-code"
              value={form.code}
              maxLength={30}
              onChange={(event) => setForm({ ...form, code: event.target.value })}
              placeholder="Ex. ANNUAL"
              required
            />
          </div>
          <div className="field">
            <label htmlFor="lt-name">Nom *</label>
            <input
              id="lt-name"
              value={form.name}
              maxLength={100}
              onChange={(event) => setForm({ ...form, name: event.target.value })}
              placeholder="Ex. Congé annuel"
              required
            />
          </div>
          <div className="field span-2">
            <label htmlFor="lt-description">Description</label>
            <input
              id="lt-description"
              value={form.description}
              maxLength={500}
              onChange={(event) => setForm({ ...form, description: event.target.value })}
            />
          </div>
          <div className="field">
            <label htmlFor="lt-entitlement">Droit annuel par défaut (jours)</label>
            <input
              id="lt-entitlement"
              type="number"
              min={0}
              step="0.5"
              value={form.defaultAnnualEntitlement}
              onChange={(event) => setForm({ ...form, defaultAnnualEntitlement: event.target.value })}
            />
            <span className="field__hint">Utilisé pour initialiser le solde des nouveaux employés.</span>
          </div>
        </div>
        <div className="stack-sm">
          <label className="row" style={{ gap: 8, fontWeight: 500 }}>
            <input
              type="checkbox"
              checked={form.paid}
              onChange={(event) => setForm({ ...form, paid: event.target.checked })}
            />
            Congé rémunéré
          </label>
          <label className="row" style={{ gap: 8, fontWeight: 500 }}>
            <input
              type="checkbox"
              checked={form.deductsBalance}
              onChange={(event) => setForm({ ...form, deductsBalance: event.target.checked })}
            />
            Décompté du solde de l’employé
          </label>
          <label className="row" style={{ gap: 8, fontWeight: 500 }}>
            <input
              type="checkbox"
              checked={form.requiresJustification}
              onChange={(event) => setForm({ ...form, requiresJustification: event.target.checked })}
            />
            Justificatif (motif) obligatoire
          </label>
          <label className="row" style={{ gap: 8, fontWeight: 500 }}>
            <input
              type="checkbox"
              checked={form.active}
              onChange={(event) => setForm({ ...form, active: event.target.checked })}
            />
            Type actif (proposé aux employés)
          </label>
        </div>
      </form>
    </Modal>
  );
}

function TypesPanel() {
  const [success, setSuccess] = useState<string | null>(null);
  const [dialog, setDialog] = useState<{ type: LeaveTypeResponse | null } | null>(null);
  const state = useApi<LeaveTypeResponse[]>(() => api.get<LeaveTypeResponse[]>('/leave-types').then((r) => r.data), []);

  return (
    <div className="stack">
      {success && <Alert tone="success">{success}</Alert>}
      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Types de congés</div>
            <div className="card__subtitle">Paramétrez les catégories de congé, leur rémunération et leur impact sur le solde.</div>
          </div>
          <button type="button" className="btn btn-primary" onClick={() => setDialog({ type: null })}>
            ＋ Nouveau type
          </button>
        </div>
        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des types…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : (state.data ?? []).length === 0 ? (
          <EmptyState icon="calendar" title="Aucun type de congé" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Code</th>
                  <th>Nom</th>
                  <th className="num">Droit annuel</th>
                  <th>Rémunéré</th>
                  <th>Décompté</th>
                  <th>Justificatif</th>
                  <th>Statut</th>
                  <th className="actions">Actions</th>
                </tr>
              </thead>
              <tbody>
                {(state.data ?? []).map((type) => (
                  <tr key={type.id}>
                    <td className="mono">{type.code}</td>
                    <td>
                      <div style={{ fontWeight: 600 }}>{type.name}</div>
                      {type.description && <div className="small muted">{type.description}</div>}
                    </td>
                    <td className="num">{fmtNumber(type.defaultAnnualEntitlement)}</td>
                    <td>{type.paid ? 'Oui' : 'Non'}</td>
                    <td>{type.deductsBalance ? 'Oui' : 'Non'}</td>
                    <td>{type.requiresJustification ? 'Obligatoire' : 'Non'}</td>
                    <td>
                      {type.active ? (
                        <StatusBadge meta={{ label: 'Actif', tone: 'success' }} />
                      ) : (
                        <StatusBadge meta={{ label: 'Inactif', tone: 'neutral' }} />
                      )}
                    </td>
                    <td className="actions">
                      <button type="button" className="btn btn-secondary btn-sm" onClick={() => setDialog({ type })}>
                        Modifier
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <LeaveTypeDialog
        target={dialog}
        onClose={() => setDialog(null)}
        onDone={(message) => {
          setDialog(null);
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

export function LeaveApprovalsPage() {
  const { hasPerm, user } = useAuth();
  const isAdmin = user?.roleCode === 'ADMIN';
  const canManager = hasPerm('leave:review:manager');
  const canHr = hasPerm('leave:review:hr');
  const canManage = hasPerm('leave:manage');

  const tabs = useMemo(() => {
    const items: TabItem<TabId>[] = [];
    if (canManager) items.push({ id: 'manager', label: 'Validation manager' });
    if (canHr) items.push({ id: 'hr', label: isAdmin ? 'Demandes des RH' : 'Validation RH' });
    if (canManage) {
      items.push({ id: 'balances', label: 'Soldes' });
      items.push({ id: 'types', label: 'Types de congés' });
    }
    return items;
  }, [canManager, canHr, canManage, isAdmin]);

  const [active, setActive] = useState<TabId | null>(null);
  const current: TabId | null = active && tabs.some((tab) => tab.id === active) ? active : (tabs[0]?.id ?? null);

  return (
    <div className="stack">
      <PageHeader
        title="Validation des congés"
        subtitle={
          isAdmin
            ? 'Validez ou refusez les demandes de congé des responsables RH.'
            : 'Traitez les demandes de congé et paramétrez les types de congés et les soldes.'
        }
      />
      {tabs.length === 0 ? (
        <EmptyState icon="lock" title="Aucune action de validation disponible">
          Votre rôle ne dispose d’aucune permission de validation ou de gestion des congés.
        </EmptyState>
      ) : (
        <>
          <Tabs items={tabs} active={current as TabId} onChange={(id) => setActive(id)} />
          {current === 'manager' && <RequestsPanel level="manager" />}
          {current === 'hr' && <RequestsPanel level="hr" />}
          {current === 'balances' && <BalancesPanel />}
          {current === 'types' && <TypesPanel />}
        </>
      )}
    </div>
  );
}

export type { LeaveStatus };
