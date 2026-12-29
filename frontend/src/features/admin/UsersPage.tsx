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
  Pagination,
  TempPasswordDialog,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { fmtDateTime, ROLE_LABELS, roleLabel } from '../../shared/lib/format';
import type {
  CreatedUserResponse,
  PageResponse,
  ResetPasswordResponse,
  RoleResponse,
  UserResponse,
} from '../../types/api';

const PAGE_SIZE = 10;

/* ============================================================
   Dialogue création / modification d'utilisateur
   ============================================================ */

function UserDialog({
  target,
  roles,
  isSelf,
  onClose,
  onCreated,
  onUpdated,
}: {
  target: { user: UserResponse | null } | null;
  roles: RoleResponse[];
  isSelf: (user: UserResponse) => boolean;
  onClose: () => void;
  onCreated: (result: CreatedUserResponse) => void;
  onUpdated: (message: string) => void;
}) {
  const editing = target?.user ?? null;
  const [email, setEmail] = useState('');
  const [roleCode, setRoleCode] = useState('EMPLOYEE');
  const [loadedKey, setLoadedKey] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const key = target ? (editing ? `edit-${editing.id}` : 'new') : null;
  if (target && loadedKey !== key) {
    setLoadedKey(key);
    setEmail(editing?.email ?? '');
    setRoleCode(editing?.roleCode ?? 'EMPLOYEE');
    setError(null);
    setTouched(false);
  }
  if (!target && loadedKey !== null) {
    setLoadedKey(null);
  }

  const roleOptions = roles.length > 0 ? roles : Object.entries(ROLE_LABELS).map(([code, name]) => ({ code, name }));
  const selfEdit = editing != null && isSelf(editing);
  const emailInvalid = touched && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim());

  const close = () => {
    if (!busy) onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!email.trim() || !roleCode || emailInvalid) return;
    setBusy(true);
    setError(null);
    try {
      if (editing) {
        const payload: { email: string; roleCode?: string } = { email: email.trim().toLowerCase() };
        if (!selfEdit && roleCode !== editing.roleCode) payload.roleCode = roleCode;
        await api.patch(`/users/${editing.id}`, payload);
        onUpdated('Compte utilisateur mis à jour.');
      } else {
        const response = await api.post<CreatedUserResponse>('/users', {
          email: email.trim().toLowerCase(),
          roleCode,
        });
        onCreated(response.data);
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
      title={editing ? 'Modifier le compte utilisateur' : 'Nouveau compte utilisateur'}
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button type="submit" form="user-form" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Créer le compte'}
          </button>
        </>
      }
    >
      <form id="user-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="field">
          <label htmlFor="user-email">E-mail *</label>
          <input
            id="user-email"
            type="email"
            value={email}
            maxLength={190}
            placeholder="prenom.nom@entreprise.tn"
            onChange={(event) => setEmail(event.target.value)}
            required
          />
          {emailInvalid && <span className="field__error">Format d’e-mail invalide.</span>}
          {touched && !email.trim() && <span className="field__error">L’e-mail est obligatoire.</span>}
        </div>
        <div className="field">
          <label htmlFor="user-role">Rôle *</label>
          <select
            id="user-role"
            value={roleCode}
            onChange={(event) => setRoleCode(event.target.value)}
            disabled={selfEdit}
            required
          >
            {roleOptions.map((role) => (
              <option key={role.code} value={role.code}>
                {role.name} ({role.code})
              </option>
            ))}
          </select>
          {selfEdit ? (
            <span className="field__hint">Vous ne pouvez pas modifier votre propre rôle.</span>
          ) : (
            <span className="field__hint">
              Un compte créé ici est autonome : contrairement à la création d’un employé, il ne crée pas de dossier
              employé. Pour un collaborateur, passez plutôt par « Employés → Nouvel employé ».
            </span>
          )}
        </div>
        {!editing && (
          <Alert tone="info">
            Un mot de passe temporaire sera généré et affiché une seule fois. L’utilisateur devra le changer à sa
            première connexion.
          </Alert>
        )}
      </form>
    </Modal>
  );
}

/* ============================================================
   Page
   ============================================================ */

export function UsersPage() {
  const { hasPerm, user: currentUser } = useAuth();
  const canManage = hasPerm('user:manage');
  const canReadRoles = hasPerm('role:read');

  const [search, setSearch] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [page, setPage] = useState(0);
  const [flash, setFlash] = useState<string | null>(null);
  const [dialog, setDialog] = useState<{ user: UserResponse | null } | null>(null);
  const [tempPassword, setTempPassword] = useState<{ title: string; password: string; message: string } | null>(null);
  const [statusTarget, setStatusTarget] = useState<UserResponse | null>(null);
  const [resetTarget, setResetTarget] = useState<UserResponse | null>(null);
  const [actionBusy, setActionBusy] = useState(false);
  const [actionError, setActionError] = useState<ApiErrorInfo | null>(null);

  const rolesState = useApi<RoleResponse[]>(
    () => (canReadRoles ? api.get<RoleResponse[]>('/roles').then((r) => r.data) : Promise.resolve([])),
    [canReadRoles],
  );

  const state = useApi<PageResponse<UserResponse>>(
    () =>
      api
        .get<PageResponse<UserResponse>>('/users', {
          params: {
            page,
            size: PAGE_SIZE,
            search: appliedSearch || undefined,
            roleCode: roleFilter || undefined,
          },
        })
        .then((r) => r.data),
    [page, appliedSearch, roleFilter],
  );

  const roles = useMemo(() => rolesState.data ?? [], [rolesState.data]);
  const data = state.data;
  const isSelf = (candidate: UserResponse) => currentUser?.id === candidate.id;

  const applySearch = () => {
    setAppliedSearch(search.trim());
    setPage(0);
  };

  const toggleStatus = async () => {
    if (!statusTarget) return;
    setActionBusy(true);
    setActionError(null);
    const enabling = !statusTarget.enabled;
    try {
      await api.patch(`/users/${statusTarget.id}/status`, { enabled: enabling });
      setStatusTarget(null);
      setFlash(
        enabling
          ? `Le compte ${statusTarget.email} a été réactivé.`
          : `Le compte ${statusTarget.email} a été désactivé et ses sessions révoquées.`,
      );
      state.reload();
    } catch (err) {
      setActionError(toApiError(err));
    } finally {
      setActionBusy(false);
    }
  };

  const resetPassword = async () => {
    if (!resetTarget) return;
    setActionBusy(true);
    setActionError(null);
    try {
      const response = await api.post<ResetPasswordResponse>(`/users/${resetTarget.id}/reset-password`);
      setResetTarget(null);
      setTempPassword({
        title: 'Mot de passe réinitialisé',
        password: response.data.temporaryPassword,
        message: response.data.message,
      });
      state.reload();
    } catch (err) {
      setActionError(toApiError(err));
    } finally {
      setActionBusy(false);
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title="Utilisateurs"
        subtitle="Gérez les comptes applicatifs : création, rôle, activation/désactivation et réinitialisation de mot de passe."
        actions={
          canManage ? (
            <button type="button" className="btn btn-primary" onClick={() => setDialog({ user: null })}>
              ＋ Nouveau compte
            </button>
          ) : undefined
        }
      />

      {flash && <Alert tone="success">{flash}</Alert>}

      <div className="card">
        <div className="card__body" style={{ paddingBottom: 12 }}>
          <form
            className="row"
            style={{ flexWrap: 'wrap', gap: 10 }}
            onSubmit={(event) => {
              event.preventDefault();
              applySearch();
            }}
          >
            <input
              type="search"
              placeholder="Rechercher par e-mail…"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              style={{ minWidth: 220, flex: '1 1 220px' }}
              aria-label="Rechercher un utilisateur"
            />
            <select
              aria-label="Rôle"
              value={roleFilter}
              onChange={(event) => {
                setRoleFilter(event.target.value);
                setPage(0);
              }}
              style={{ width: 190 }}
            >
              <option value="">Tous les rôles</option>
              {Object.entries(ROLE_LABELS).map(([code, label]) => (
                <option key={code} value={code}>
                  {label}
                </option>
              ))}
            </select>
            <button type="submit" className="btn btn-primary">
              Rechercher
            </button>
            <button
              type="button"
              className="btn btn-ghost"
              onClick={() => {
                setSearch('');
                setAppliedSearch('');
                setRoleFilter('');
                setPage(0);
              }}
            >
              Réinitialiser
            </button>
          </form>
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Comptes utilisateurs</div>
            <div className="card__subtitle">
              {data ? `${data.totalElements} compte(s)` : 'Chargement…'}
              {appliedSearch ? ` · recherche « ${appliedSearch} »` : ''}
            </div>
          </div>
        </div>

        {state.loading && !data ? (
          <LoadingBlock label="Chargement des utilisateurs…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState icon="users" title="Aucun utilisateur trouvé">
            Modifiez les critères de recherche ou créez un nouveau compte.
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>E-mail</th>
                    <th>Rôle</th>
                    <th>Statut</th>
                    <th>Mot de passe</th>
                    <th>Dernière connexion</th>
                    <th>Créé le</th>
                    {canManage && <th className="actions">Actions</th>}
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((account) => (
                    <tr key={account.id}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{account.email}</div>
                        {isSelf(account) && <span className="small muted">Vous</span>}
                      </td>
                      <td>
                        <Badge tone={account.roleCode === 'ADMIN' ? 'primary' : 'neutral'}>
                          {roleLabel(account.roleCode)}
                        </Badge>
                      </td>
                      <td>
                        {account.enabled ? (
                          <Badge tone="success">Actif</Badge>
                        ) : (
                          <Badge tone="danger">Désactivé</Badge>
                        )}{' '}
                        {account.locked && <Badge tone="warning">Verrouillé</Badge>}
                      </td>
                      <td>
                        {account.mustChangePassword ? (
                          <Badge tone="warning">Changement requis</Badge>
                        ) : (
                          <span className="small muted">Définitif</span>
                        )}
                      </td>
                      <td>{account.lastLoginAt ? fmtDateTime(account.lastLoginAt) : <span className="muted">Jamais</span>}</td>
                      <td>{fmtDateTime(account.createdAt)}</td>
                      {canManage && (
                        <td className="actions">
                          <div className="row" style={{ justifyContent: 'flex-end', gap: 6, flexWrap: 'wrap' }}>
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              onClick={() => setDialog({ user: account })}
                            >
                              Modifier
                            </button>
                            <button
                              type="button"
                              className="btn btn-ghost btn-sm"
                              onClick={() => {
                                setActionError(null);
                                setResetTarget(account);
                              }}
                            >
                              Réinitialiser MDP
                            </button>
                            {!isSelf(account) && (
                              <button
                                type="button"
                                className={account.enabled ? 'btn btn-danger btn-sm' : 'btn btn-success btn-sm'}
                                onClick={() => {
                                  setActionError(null);
                                  setStatusTarget(account);
                                }}
                              >
                                {account.enabled ? 'Désactiver' : 'Réactiver'}
                              </button>
                            )}
                          </div>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div style={{ padding: '0 18px 14px' }}>
              <Pagination
                page={data.page}
                size={data.size}
                totalElements={data.totalElements}
                totalPages={data.totalPages}
                onChange={setPage}
              />
            </div>
          </>
        )}
      </div>

      <UserDialog
        target={dialog}
        roles={roles}
        isSelf={isSelf}
        onClose={() => setDialog(null)}
        onCreated={(result) => {
          setDialog(null);
          setTempPassword({
            title: 'Compte utilisateur créé',
            password: result.temporaryPassword,
            message: result.message,
          });
          setPage(0);
          state.reload();
        }}
        onUpdated={(message) => {
          setDialog(null);
          setFlash(message);
          state.reload();
        }}
      />

      <ConfirmDialog
        open={statusTarget != null}
        title={statusTarget?.enabled ? 'Désactiver le compte' : 'Réactiver le compte'}
        message={
          statusTarget ? (
            statusTarget.enabled ? (
              <>
                Souhaitez-vous vraiment désactiver <strong>{statusTarget.email}</strong> ? Ses sessions actives seront
                immédiatement révoquées et il ne pourra plus se connecter.
              </>
            ) : (
              <>
                Souhaitez-vous réactiver <strong>{statusTarget.email}</strong> ? Il pourra de nouveau se connecter avec
                son mot de passe actuel.
              </>
            )
          ) : null
        }
        confirmLabel={statusTarget?.enabled ? 'Désactiver le compte' : 'Réactiver le compte'}
        tone={statusTarget?.enabled ? 'danger' : 'success'}
        busy={actionBusy}
        error={actionError}
        onClose={() => {
          if (!actionBusy) setStatusTarget(null);
        }}
        onConfirm={toggleStatus}
      />

      <ConfirmDialog
        open={resetTarget != null}
        title="Réinitialiser le mot de passe"
        message={
          resetTarget ? (
            <>
              Souhaitez-vous réinitialiser le mot de passe de <strong>{resetTarget.email}</strong> ? Un mot de passe
              temporaire sera généré et affiché une seule fois ; les sessions actives de ce compte seront révoquées.
            </>
          ) : null
        }
        confirmLabel="Réinitialiser le mot de passe"
        tone="primary"
        busy={actionBusy}
        error={actionError}
        onClose={() => {
          if (!actionBusy) setResetTarget(null);
        }}
        onConfirm={resetPassword}
      />

      <TempPasswordDialog
        open={tempPassword != null}
        title={tempPassword?.title ?? ''}
        password={tempPassword?.password ?? ''}
        message={tempPassword?.message}
        onClose={() => setTempPassword(null)}
      />
    </div>
  );
}
