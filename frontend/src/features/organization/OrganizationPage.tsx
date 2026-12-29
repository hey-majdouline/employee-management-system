import { useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  Badge,
  ConfirmDialog,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Tabs,
  type TabItem,
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import { fmtDate, fmtWeekdayDate } from '../../shared/lib/format';
import type { DepartmentResponse, HolidayResponse, PositionResponse } from '../../types/api';

type TabId = 'departments' | 'positions' | 'holidays';

/* ============================================================
   Dialogue département
   ============================================================ */

function DepartmentDialog({
  target,
  onClose,
  onDone,
}: {
  target: { department: DepartmentResponse | null } | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const editing = target?.department ?? null;
  const [code, setCode] = useState('');
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [active, setActive] = useState(true);
  const [loadedKey, setLoadedKey] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const key = target ? (editing ? `edit-${editing.id}` : 'new') : null;
  if (target && loadedKey !== key) {
    setLoadedKey(key);
    setCode(editing?.code ?? '');
    setName(editing?.name ?? '');
    setDescription(editing?.description ?? '');
    setActive(editing?.active ?? true);
    setError(null);
    setTouched(false);
  }
  if (!target && loadedKey !== null) {
    setLoadedKey(null);
  }

  const close = () => {
    if (!busy) onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!code.trim() || !name.trim()) return;
    setBusy(true);
    setError(null);
    const payload = {
      code: code.trim().toUpperCase(),
      name: name.trim(),
      description: description.trim() || null,
      active,
    };
    try {
      if (editing) {
        await api.patch(`/departments/${editing.id}`, payload);
        onDone('Département mis à jour.');
      } else {
        await api.post('/departments', payload);
        onDone('Département créé.');
      }
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={editing ? 'Modifier le département' : 'Nouveau département'}
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="department-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Créer le département'}
          </button>
        </>
      }
    >
      <form id="department-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="form-grid">
          <div className="field">
            <label htmlFor="dept-code">Code *</label>
            <input
              id="dept-code"
              value={code}
              maxLength={20}
              placeholder="Ex. IT"
              onChange={(event) => setCode(event.target.value)}
              required
            />
            {touched && !code.trim() && <span className="field__error">Le code est obligatoire.</span>}
          </div>
          <div className="field">
            <label htmlFor="dept-name">Nom *</label>
            <input
              id="dept-name"
              value={name}
              maxLength={100}
              placeholder="Ex. Informatique"
              onChange={(event) => setName(event.target.value)}
              required
            />
            {touched && !name.trim() && <span className="field__error">Le nom est obligatoire.</span>}
          </div>
          <div className="field span-2">
            <label htmlFor="dept-desc">Description</label>
            <textarea
              id="dept-desc"
              value={description}
              maxLength={500}
              placeholder="Rôle et périmètre du département (facultatif)…"
              onChange={(event) => setDescription(event.target.value)}
            />
          </div>
        </div>
        <label className="row" style={{ gap: 8, cursor: 'pointer' }}>
          <input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />
          <span>Département actif (proposé lors de la création d’un employé)</span>
        </label>
      </form>
    </Modal>
  );
}

/* ============================================================
   Dialogue poste
   ============================================================ */

function PositionDialog({
  target,
  onClose,
  onDone,
}: {
  target: { position: PositionResponse | null } | null;
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const editing = target?.position ?? null;
  const [code, setCode] = useState('');
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [active, setActive] = useState(true);
  const [loadedKey, setLoadedKey] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const key = target ? (editing ? `edit-${editing.id}` : 'new') : null;
  if (target && loadedKey !== key) {
    setLoadedKey(key);
    setCode(editing?.code ?? '');
    setTitle(editing?.title ?? '');
    setDescription(editing?.description ?? '');
    setActive(editing?.active ?? true);
    setError(null);
    setTouched(false);
  }
  if (!target && loadedKey !== null) {
    setLoadedKey(null);
  }

  const close = () => {
    if (!busy) onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!code.trim() || !title.trim()) return;
    setBusy(true);
    setError(null);
    const payload = {
      code: code.trim().toUpperCase(),
      title: title.trim(),
      description: description.trim() || null,
      active,
    };
    try {
      if (editing) {
        await api.patch(`/positions/${editing.id}`, payload);
        onDone('Poste mis à jour.');
      } else {
        await api.post('/positions', payload);
        onDone('Poste créé.');
      }
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={editing ? 'Modifier le poste' : 'Nouveau poste'}
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="position-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Créer le poste'}
          </button>
        </>
      }
    >
      <form id="position-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="form-grid">
          <div className="field">
            <label htmlFor="pos-code">Code *</label>
            <input
              id="pos-code"
              value={code}
              maxLength={20}
              placeholder="Ex. DEV"
              onChange={(event) => setCode(event.target.value)}
              required
            />
            {touched && !code.trim() && <span className="field__error">Le code est obligatoire.</span>}
          </div>
          <div className="field">
            <label htmlFor="pos-title">Intitulé *</label>
            <input
              id="pos-title"
              value={title}
              maxLength={100}
              placeholder="Ex. Développeur full-stack"
              onChange={(event) => setTitle(event.target.value)}
              required
            />
            {touched && !title.trim() && <span className="field__error">L’intitulé est obligatoire.</span>}
          </div>
          <div className="field span-2">
            <label htmlFor="pos-desc">Description</label>
            <textarea
              id="pos-desc"
              value={description}
              maxLength={500}
              placeholder="Missions principales du poste (facultatif)…"
              onChange={(event) => setDescription(event.target.value)}
            />
          </div>
        </div>
        <label className="row" style={{ gap: 8, cursor: 'pointer' }}>
          <input type="checkbox" checked={active} onChange={(event) => setActive(event.target.checked)} />
          <span>Poste actif (proposé lors de la création d’un employé)</span>
        </label>
      </form>
    </Modal>
  );
}

/* ============================================================
   Onglet départements
   ============================================================ */

function DepartmentsTab({ canManage, onFlash }: { canManage: boolean; onFlash: (message: string) => void }) {
  const state = useApi<DepartmentResponse[]>(() => api.get<DepartmentResponse[]>('/departments').then((r) => r.data), []);
  const [dialog, setDialog] = useState<{ department: DepartmentResponse | null } | null>(null);

  return (
    <div className="card">
      <div className="card__header">
        <div>
          <div className="card__title">Départements</div>
          <div className="card__subtitle">
            {state.data ? `${state.data.length} département(s)` : 'Chargement…'}
          </div>
        </div>
        {canManage && (
          <button type="button" className="btn btn-primary" onClick={() => setDialog({ department: null })}>
            ＋ Nouveau département
          </button>
        )}
      </div>
      {state.loading && !state.data ? (
        <LoadingBlock label="Chargement des départements…" />
      ) : state.error ? (
        <div className="card__body">
          <ErrorAlert error={state.error} />
        </div>
      ) : !state.data || state.data.length === 0 ? (
        <EmptyState icon="building" title="Aucun département">
          Créez le premier département pour structurer l’organisation.
        </EmptyState>
      ) : (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Nom</th>
                <th>Description</th>
                <th>Statut</th>
                {canManage && <th className="actions">Actions</th>}
              </tr>
            </thead>
            <tbody>
              {state.data.map((dept) => (
                <tr key={dept.id}>
                  <td>
                    <span className="mono">{dept.code}</span>
                  </td>
                  <td style={{ fontWeight: 600 }}>{dept.name}</td>
                  <td style={{ maxWidth: 380 }}>{dept.description ?? <span className="muted">—</span>}</td>
                  <td>{dept.active ? <Badge tone="success">Actif</Badge> : <Badge>Inactif</Badge>}</td>
                  {canManage && (
                    <td className="actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => setDialog({ department: dept })}
                      >
                        Modifier
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <DepartmentDialog
        target={dialog}
        onClose={() => setDialog(null)}
        onDone={(message) => {
          setDialog(null);
          onFlash(message);
          state.reload();
        }}
      />
    </div>
  );
}

/* ============================================================
   Onglet postes
   ============================================================ */

function PositionsTab({ canManage, onFlash }: { canManage: boolean; onFlash: (message: string) => void }) {
  const state = useApi<PositionResponse[]>(() => api.get<PositionResponse[]>('/positions').then((r) => r.data), []);
  const [dialog, setDialog] = useState<{ position: PositionResponse | null } | null>(null);

  return (
    <div className="card">
      <div className="card__header">
        <div>
          <div className="card__title">Postes</div>
          <div className="card__subtitle">{state.data ? `${state.data.length} poste(s)` : 'Chargement…'}</div>
        </div>
        {canManage && (
          <button type="button" className="btn btn-primary" onClick={() => setDialog({ position: null })}>
            ＋ Nouveau poste
          </button>
        )}
      </div>
      {state.loading && !state.data ? (
        <LoadingBlock label="Chargement des postes…" />
      ) : state.error ? (
        <div className="card__body">
          <ErrorAlert error={state.error} />
        </div>
      ) : !state.data || state.data.length === 0 ? (
        <EmptyState icon="briefcase" title="Aucun poste">
          Créez les intitulés de poste utilisés dans l’entreprise.
        </EmptyState>
      ) : (
        <div className="table-wrap">
          <table className="table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Intitulé</th>
                <th>Description</th>
                <th>Statut</th>
                {canManage && <th className="actions">Actions</th>}
              </tr>
            </thead>
            <tbody>
              {state.data.map((pos) => (
                <tr key={pos.id}>
                  <td>
                    <span className="mono">{pos.code}</span>
                  </td>
                  <td style={{ fontWeight: 600 }}>{pos.title}</td>
                  <td style={{ maxWidth: 380 }}>{pos.description ?? <span className="muted">—</span>}</td>
                  <td>{pos.active ? <Badge tone="success">Actif</Badge> : <Badge>Inactif</Badge>}</td>
                  {canManage && (
                    <td className="actions">
                      <button
                        type="button"
                        className="btn btn-secondary btn-sm"
                        onClick={() => setDialog({ position: pos })}
                      >
                        Modifier
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <PositionDialog
        target={dialog}
        onClose={() => setDialog(null)}
        onDone={(message) => {
          setDialog(null);
          onFlash(message);
          state.reload();
        }}
      />
    </div>
  );
}

/* ============================================================
   Onglet jours fériés
   ============================================================ */

function HolidaysTab({ canManage, onFlash }: { canManage: boolean; onFlash: (message: string) => void }) {
  const currentYear = new Date().getFullYear();
  const [year, setYear] = useState<string>(String(currentYear));
  const [date, setDate] = useState('');
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<HolidayResponse | null>(null);
  const deleteAction = useAction();

  const state = useApi<HolidayResponse[]>(
    () =>
      api
        .get<HolidayResponse[]>('/public-holidays', { params: { year: year ? Number(year) : undefined } })
        .then((r) => r.data),
    [year],
  );

  const years = useMemo(() => {
    const list: number[] = [];
    for (let y = currentYear - 1; y <= currentYear + 3; y += 1) list.push(y);
    return list;
  }, [currentYear]);

  const addHoliday = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!date || !name.trim()) return;
    setBusy(true);
    setError(null);
    try {
      await api.post('/public-holidays', { date, name: name.trim() });
      setDate('');
      setName('');
      setTouched(false);
      onFlash('Jour férié ajouté au calendrier.');
      state.reload();
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  const confirmDelete = async () => {
    if (!deleteTarget) return;
    const result = await deleteAction.run(() =>
      api.delete(`/public-holidays/${deleteTarget.id}`).then(() => true),
    );
    if (result) {
      setDeleteTarget(null);
      onFlash('Jour férié supprimé.');
      state.reload();
    }
  };

  return (
    <div className="stack">
      {canManage && (
        <form className="card" onSubmit={addHoliday} noValidate>
          <div className="card__header">
            <div>
              <div className="card__title">Ajouter un jour férié</div>
              <div className="card__subtitle">
                Les jours fériés sont exclus du décompte des congés et du calcul des absences automatiques.
              </div>
            </div>
          </div>
          <div className="card__body stack-sm">
            <ErrorAlert error={error} />
            <div className="row" style={{ flexWrap: 'wrap', alignItems: 'flex-end', gap: 12 }}>
              <div className="field" style={{ width: 190 }}>
                <label htmlFor="holiday-date">Date *</label>
                <input
                  id="holiday-date"
                  type="date"
                  value={date}
                  onChange={(event) => setDate(event.target.value)}
                  required
                />
              </div>
              <div className="field" style={{ flex: '1 1 240px', minWidth: 220 }}>
                <label htmlFor="holiday-name">Libellé *</label>
                <input
                  id="holiday-name"
                  value={name}
                  maxLength={100}
                  placeholder="Ex. Fête de l’Indépendance"
                  onChange={(event) => setName(event.target.value)}
                  required
                />
              </div>
              <button type="submit" className="btn btn-primary" disabled={busy}>
                {busy ? 'Ajout…' : '＋ Ajouter'}
              </button>
            </div>
            {touched && (!date || !name.trim()) && (
              <span className="field__error">La date et le libellé sont obligatoires.</span>
            )}
          </div>
        </form>
      )}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Calendrier des jours fériés</div>
            <div className="card__subtitle">
              {state.data ? `${state.data.length} jour(s) férié(s)` : 'Chargement…'}
            </div>
          </div>
          <div className="row">
            <label htmlFor="holiday-year" className="small muted">
              Année
            </label>
            <select id="holiday-year" value={year} onChange={(event) => setYear(event.target.value)} style={{ width: 120 }}>
              <option value="">Toutes</option>
              {years.map((y) => (
                <option key={y} value={y}>
                  {y}
                </option>
              ))}
            </select>
          </div>
        </div>
        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des jours fériés…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !state.data || state.data.length === 0 ? (
          <EmptyState icon="calendar" title="Aucun jour férié sur cette période">
            Ajoutez les jours fériés légaux et internes de l’entreprise.
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Jour</th>
                  <th>Libellé</th>
                  {canManage && <th className="actions">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {state.data.map((holiday) => (
                  <tr key={holiday.id}>
                    <td style={{ fontWeight: 600 }}>{fmtDate(holiday.date)}</td>
                    <td style={{ textTransform: 'capitalize' }}>{fmtWeekdayDate(holiday.date)}</td>
                    <td>{holiday.name}</td>
                    {canManage && (
                      <td className="actions">
                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          onClick={() => {
                            deleteAction.setError(null);
                            setDeleteTarget(holiday);
                          }}
                        >
                          Supprimer
                        </button>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <ConfirmDialog
        open={deleteTarget != null}
        title="Supprimer le jour férié"
        message={
          deleteTarget ? (
            <>
              Supprimer le jour férié du <strong>{fmtDate(deleteTarget.date)}</strong> ({deleteTarget.name}) ? Les congés
              déjà approuvés ne sont pas recalculés.
            </>
          ) : null
        }
        confirmLabel="Supprimer"
        tone="danger"
        busy={deleteAction.busy}
        error={deleteAction.error}
        onClose={() => {
          if (!deleteAction.busy) setDeleteTarget(null);
        }}
        onConfirm={confirmDelete}
      />
    </div>
  );
}

/* ============================================================
   Page
   ============================================================ */

export function OrganizationPage() {
  const { hasPerm } = useAuth();
  const canManageOrg = hasPerm('organization:manage');
  const canManageHolidays = hasPerm('holiday:manage');
  const [active, setActive] = useState<TabId>('departments');
  const [flash, setFlash] = useState<string | null>(null);

  const tabs: TabItem<TabId>[] = [
    { id: 'departments', label: 'Départements' },
    { id: 'positions', label: 'Postes' },
    { id: 'holidays', label: 'Jours fériés' },
  ];

  return (
    <div className="stack">
      <PageHeader
        title="Organisation"
        subtitle="Gérez les départements, les postes et le calendrier des jours fériés utilisés par les congés, le pointage et les documents."
      />

      {flash && <Alert tone="success">{flash}</Alert>}

      <Tabs
        items={tabs}
        active={active}
        onChange={(id) => {
          setActive(id);
          setFlash(null);
        }}
      />

      {active === 'departments' && (
        <DepartmentsTab
          canManage={canManageOrg}
          onFlash={(message) => {
            setFlash(message);
          }}
        />
      )}
      {active === 'positions' && (
        <PositionsTab
          canManage={canManageOrg}
          onFlash={(message) => {
            setFlash(message);
          }}
        />
      )}
      {active === 'holidays' && (
        <HolidaysTab
          canManage={canManageHolidays}
          onFlash={(message) => {
            setFlash(message);
          }}
        />
      )}
    </div>
  );
}
