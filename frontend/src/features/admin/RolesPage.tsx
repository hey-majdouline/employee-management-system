import { useEffect, useMemo, useState } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  Badge,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { roleLabel } from '../../shared/lib/format';
import type { PermissionResponse, RoleResponse } from '../../types/api';

const GROUPS: { prefix: string; label: string }[] = [
  { prefix: 'auth', label: 'Authentification' },
  { prefix: 'dashboard', label: 'Tableaux de bord' },
  { prefix: 'user', label: 'Utilisateurs' },
  { prefix: 'role', label: 'Rôles & permissions' },
  { prefix: 'employee', label: 'Employés' },
  { prefix: 'organization', label: 'Organisation' },
  { prefix: 'holiday', label: 'Jours fériés' },
  { prefix: 'leave', label: 'Congés' },
  { prefix: 'attendance', label: 'Pointage' },
  { prefix: 'absence', label: 'Absences' },
  { prefix: 'document', label: 'Documents' },
  { prefix: 'notification', label: 'Notifications' },
  { prefix: 'setting', label: 'Paramètres' },
  { prefix: 'audit', label: 'Audit' },
];

function groupOf(code: string): string {
  const prefix = code.split(':')[0];
  return GROUPS.find((g) => g.prefix === prefix)?.label ?? 'Autres';
}

export function RolesPage() {
  const { hasPerm, refreshMe } = useAuth();
  const canManage = hasPerm('role:manage');
  const rolesState = useApi<RoleResponse[]>(() => api.get<RoleResponse[]>('/roles').then((r) => r.data), []);
  const permsState = useApi<PermissionResponse[]>(() => api.get<PermissionResponse[]>('/permissions').then((r) => r.data), []);

  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [draft, setDraft] = useState<Set<string>>(new Set());
  const [baseline, setBaseline] = useState<Set<string>>(new Set());
  const [initializedFor, setInitializedFor] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [flash, setFlash] = useState<string | null>(null);

  const roles = useMemo(() => rolesState.data ?? [], [rolesState.data]);
  const permissions = useMemo(() => permsState.data ?? [], [permsState.data]);

  const effectiveId = selectedId ?? roles[0]?.id ?? null;
  const selectedRole = roles.find((r) => r.id === effectiveId) ?? null;

  useEffect(() => {
    if (!selectedRole) return;
    const key = `${selectedRole.id}:${selectedRole.permissions.length}:${selectedRole.permissions.join(',')}`;
    if (initializedFor !== key) {
      setInitializedFor(key);
      const set = new Set(selectedRole.permissions);
      setDraft(set);
      setBaseline(set);
      setError(null);
    }
  }, [selectedRole, initializedFor]);

  const grouped = useMemo(() => {
    const map = new Map<string, PermissionResponse[]>();
    for (const perm of permissions) {
      const label = groupOf(perm.code);
      const list = map.get(label) ?? [];
      list.push(perm);
      map.set(label, list);
    }
    return GROUPS.map((g) => ({ label: g.label, items: map.get(g.label) ?? [] }))
      .concat([{ label: 'Autres', items: map.get('Autres') ?? [] }])
      .filter((group) => group.items.length > 0);
  }, [permissions]);

  const dirty = useMemo(() => {
    if (draft.size !== baseline.size) return true;
    for (const code of draft) if (!baseline.has(code)) return true;
    return false;
  }, [draft, baseline]);

  const toggle = (code: string) => {
    setDraft((previous) => {
      const next = new Set(previous);
      if (next.has(code)) next.delete(code);
      else next.add(code);
      return next;
    });
  };

  const selectRole = (id: number) => {
    if (busy) return;
    setSelectedId(id);
    setFlash(null);
    setError(null);
  };

  const save = async () => {
    if (!selectedRole) return;
    setBusy(true);
    setError(null);
    setFlash(null);
    try {
      await api.put(`/roles/${selectedRole.id}/permissions`, { permissions: Array.from(draft) });
      setFlash(
        `Permissions du rôle « ${selectedRole.name} » enregistrées (${draft.size} permission(s)). Les utilisateurs concernés verront leurs droits actualisés à leur prochaine connexion ou au prochain rafraîchissement de session.`,
      );
      await Promise.all([rolesState.reload(), refreshMe()]);
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  if (rolesState.loading && !rolesState.data) return <LoadingBlock label="Chargement des rôles…" />;
  if (rolesState.error) return <ErrorAlert error={rolesState.error} />;

  return (
    <div className="stack">
      <PageHeader
        title="Rôles & permissions"
        subtitle="Consultez les rôles et ajustez, pour chacun, la liste des permissions accordées (contrôle d’accès côté serveur)."
      />

      {flash && <Alert tone="success">{flash}</Alert>}
      {error && <ErrorAlert error={error} />}
      {!canManage && (
        <Alert tone="info">
          Vous consultez les rôles en lecture seule. La modification des permissions nécessite la permission{' '}
          <span className="mono">role:manage</span>.
        </Alert>
      )}

      <div className="grid grid-4">
        {roles.map((role) => (
          <button
            key={role.id}
            type="button"
            className="card"
            onClick={() => selectRole(role.id)}
            style={{
              textAlign: 'left',
              cursor: 'pointer',
              border: role.id === effectiveId ? '2px solid var(--color-primary-500)' : '1px solid var(--color-border)',
              background: 'var(--color-surface)',
              padding: 0,
            }}
            aria-pressed={role.id === effectiveId}
          >
            <div className="card__body">
              <div className="row-between">
                <strong>{roleLabel(role.code) || role.name}</strong>
                <Badge tone={role.id === effectiveId ? 'primary' : 'neutral'}>{role.permissions.length}</Badge>
              </div>
              <div className="small muted" style={{ marginTop: 4 }}>
                {role.code}
              </div>
              <div className="small" style={{ marginTop: 8 }}>
                {role.description}
              </div>
            </div>
          </button>
        ))}
      </div>

      {selectedRole ? (
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">
                Permissions — {selectedRole.name}{' '}
                <span className="mono muted" style={{ fontWeight: 500 }}>
                  ({selectedRole.code})
                </span>
              </div>
              <div className="card__subtitle">
                {draft.size} permission(s) sélectionnée(s) sur {permissions.length}
                {dirty ? ' · modifications non enregistrées' : ''}
              </div>
            </div>
            {canManage && (
              <div className="row">
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={!dirty || busy}
                  onClick={() => {
                    setDraft(new Set(baseline));
                    setError(null);
                  }}
                >
                  Annuler les changements
                </button>
                <button type="button" className="btn btn-primary" disabled={!dirty || busy} onClick={save}>
                  {busy ? 'Enregistrement…' : 'Enregistrer les permissions'}
                </button>
              </div>
            )}
          </div>
          {permsState.loading && !permsState.data ? (
            <LoadingBlock label="Chargement du référentiel de permissions…" />
          ) : permsState.error ? (
            <div className="card__body">
              <ErrorAlert error={permsState.error} />
            </div>
          ) : grouped.length === 0 ? (
            <EmptyState icon="shield" title="Aucune permission" />
          ) : (
            <div className="card__body stack">
              {grouped.map((group) => (
                <div key={group.label}>
                  <div className="small muted" style={{ fontWeight: 700, textTransform: 'uppercase', letterSpacing: '0.04em', marginBottom: 8 }}>
                    {group.label}
                  </div>
                  <div className="stack-sm" style={{ gap: 6 }}>
                    {group.items.map((perm) => {
                      const checked = draft.has(perm.code);
                      return (
                        <label
                          key={perm.code}
                          className="row"
                          style={{
                            gap: 10,
                            alignItems: 'flex-start',
                            padding: '8px 10px',
                            borderRadius: 10,
                            border: '1px solid var(--color-border)',
                            background: checked ? 'var(--color-selected-bg)' : 'var(--color-surface)',
                            cursor: canManage ? 'pointer' : 'default',
                          }}
                        >
                          <input
                            type="checkbox"
                            checked={checked}
                            disabled={!canManage || busy}
                            onChange={() => toggle(perm.code)}
                            style={{ marginTop: 3 }}
                          />
                          <span className="grow">
                            <span className="mono" style={{ fontWeight: 600, fontSize: '0.85rem' }}>
                              {perm.code}
                            </span>
                            <span className="small muted" style={{ display: 'block' }}>
                              {perm.description}
                            </span>
                          </span>
                        </label>
                      );
                    })}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      ) : (
        <EmptyState icon="shield" title="Aucun rôle" />
      )}
    </div>
  );
}
