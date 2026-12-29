import { useEffect, useMemo, useState, type FormEvent } from 'react';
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
import type { SettingResponse } from '../../types/api';

const GROUPS: { prefix: string; title: string; hint: string }[] = [
  {
    prefix: 'company.',
    title: 'Entreprise',
    hint: 'Ces informations apparaissent dans l’en-tête des documents PDF générés (attestations, certificats).',
  },
  {
    prefix: 'work.',
    title: 'Temps de travail & pointage',
    hint: 'Heures de référence, tolérance de retard et jours travaillés utilisés pour le pointage, les retards et les absences automatiques.',
  },
  {
    prefix: 'attendance.',
    title: 'Absences automatiques',
    hint: 'Paramètres de clôture des journées et de génération automatique des absences injustifiées.',
  },
  {
    prefix: 'leave.',
    title: 'Congés',
    hint: 'Règles de report des soldes de congés.',
  },
  {
    prefix: 'app.',
    title: 'Application',
    hint: 'Fuseau horaire de référence pour les calculs de dates et d’heures.',
  },
];

function groupOf(key: string): string {
  const match = GROUPS.find((g) => key.startsWith(g.prefix));
  return match ? match.title : 'Autres';
}

function inputTypeFor(type: string): string {
  switch (type) {
    case 'INTEGER':
      return 'number';
    case 'DECIMAL':
      return 'number';
    case 'TIME':
      return 'time';
    default:
      return 'text';
  }
}

export function SettingsPage() {
  const { hasPerm } = useAuth();
  const canManage = hasPerm('setting:manage');
  const state = useApi<SettingResponse[]>(() => api.get<SettingResponse[]>('/settings').then((r) => r.data), []);
  const [draft, setDraft] = useState<Record<string, string>>({});
  const [loaded, setLoaded] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [flash, setFlash] = useState<string | null>(null);

  useEffect(() => {
    if (state.data && !loaded) {
      const next: Record<string, string> = {};
      state.data.forEach((setting) => {
        next[setting.key] = setting.value;
      });
      setDraft(next);
      setLoaded(true);
    }
  }, [state.data, loaded]);

  const settings = useMemo(() => state.data ?? [], [state.data]);
  const changed = useMemo(
    () => settings.filter((setting) => draft[setting.key] !== undefined && draft[setting.key] !== setting.value),
    [settings, draft],
  );

  const groups = useMemo(() => {
    const map = new Map<string, SettingResponse[]>();
    settings.forEach((setting) => {
      const label = groupOf(setting.key);
      const list = map.get(label) ?? [];
      list.push(setting);
      map.set(label, list);
    });
    const order = GROUPS.map((g) => g.title).concat(['Autres']);
    return order.filter((label) => map.has(label)).map((label) => ({ label, items: map.get(label) ?? [] }));
  }, [settings]);

  const setValue = (key: string, value: string) => {
    setDraft((previous) => ({ ...previous, [key]: value }));
    setFlash(null);
  };

  const reset = () => {
    const next: Record<string, string> = {};
    settings.forEach((setting) => {
      next[setting.key] = setting.value;
    });
    setDraft(next);
    setError(null);
    setFlash(null);
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (changed.length === 0) return;
    const empty = changed.find((setting) => draft[setting.key].trim().length === 0);
    if (empty) {
      setError({
        status: 400,
        message: `Le paramètre « ${empty.key} » ne peut pas être vide.`,
        fieldErrors: {},
      });
      return;
    }
    setBusy(true);
    setError(null);
    setFlash(null);
    try {
      const response = await api.put<SettingResponse[]>('/settings', {
        settings: changed.map((setting) => ({ key: setting.key, value: draft[setting.key].trim() })),
      });
      const updatedByKey = new Map((response.data ?? []).map((setting) => [setting.key, setting]));
      const merged = settings.map((setting) => updatedByKey.get(setting.key) ?? setting);
      const next: Record<string, string> = {};
      merged.forEach((setting) => {
        next[setting.key] = setting.value;
      });
      state.setData(merged);
      setDraft(next);
      setFlash(`${changed.length} paramètre(s) enregistré(s). Les nouveaux réglages s’appliquent immédiatement.`);
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  if (state.loading && !state.data) return <LoadingBlock label="Chargement des paramètres…" />;
  if (state.error) return <ErrorAlert error={state.error} />;

  return (
    <div className="stack">
      <PageHeader
        title="Paramètres de l’application"
        subtitle="Configurez l’entreprise, les horaires de travail, les règles de congés et le fuseau horaire. Chaque modification est journalisée dans l’audit."
      />

      {flash && <Alert tone="success">{flash}</Alert>}
      {error && <ErrorAlert error={error} />}
      {!canManage && (
        <Alert tone="info">
          Vous consultez les paramètres en lecture seule. Toute modification nécessite la permission{' '}
          <span className="mono">setting:manage</span>.
        </Alert>
      )}

      {settings.length === 0 ? (
        <EmptyState icon="settings" title="Aucun paramètre" />
      ) : (
        <form onSubmit={submit} noValidate className="stack">
          {groups.map((group) => {
            const meta = GROUPS.find((g) => g.title === group.label);
            return (
              <div className="card" key={group.label}>
                <div className="card__header">
                  <div>
                    <div className="card__title">{group.label}</div>
                    {meta && <div className="card__subtitle">{meta.hint}</div>}
                  </div>
                </div>
                <div className="card__body">
                  <div className="form-grid">
                    {group.items.map((setting) => {
                      const value = draft[setting.key] ?? setting.value;
                      const isDirty = value !== setting.value;
                      const id = `setting-${setting.key.replace(/[^a-zA-Z0-9]/g, '-')}`;
                      return (
                        <div className="field" key={setting.key}>
                          <label htmlFor={id}>
                            {setting.description ?? setting.key}{' '}
                            <span className="mono small muted">({setting.key})</span>
                          </label>
                          {setting.type === 'BOOLEAN' ? (
                            <select
                              id={id}
                              value={value}
                              disabled={!canManage || busy}
                              onChange={(event) => setValue(setting.key, event.target.value)}
                            >
                              <option value="true">Activé (true)</option>
                              <option value="false">Désactivé (false)</option>
                            </select>
                          ) : (
                            <input
                              id={id}
                              type={inputTypeFor(setting.type)}
                              value={value}
                              disabled={!canManage || busy}
                              step={setting.type === 'DECIMAL' ? '0.5' : setting.type === 'INTEGER' ? 1 : undefined}
                              min={setting.type === 'INTEGER' || setting.type === 'DECIMAL' ? 0 : undefined}
                              onChange={(event) => setValue(setting.key, event.target.value)}
                            />
                          )}
                          <span className="field__hint">
                            Type : {setting.type}
                            {isDirty && (
                              <>
                                {' '}
                                · <Badge tone="warning">Modifié</Badge>
                              </>
                            )}
                          </span>
                        </div>
                      );
                    })}
                  </div>
                </div>
              </div>
            );
          })}

          {canManage && (
            <div className="card" style={{ position: 'sticky', bottom: 12 }}>
              <div className="card__body row-between" style={{ flexWrap: 'wrap', gap: 12 }}>
                <span className="small muted">
                  {changed.length === 0
                    ? 'Aucune modification en attente.'
                    : `${changed.length} paramètre(s) modifié(s) : ${changed.map((s) => s.key).join(', ')}`}
                </span>
                <div className="row">
                  <button type="button" className="btn btn-secondary" disabled={changed.length === 0 || busy} onClick={reset}>
                    Annuler les changements
                  </button>
                  <button type="submit" className="btn btn-primary" disabled={changed.length === 0 || busy}>
                    {busy ? 'Enregistrement…' : 'Enregistrer les modifications'}
                  </button>
                </div>
              </div>
            </div>
          )}
        </form>
      )}
    </div>
  );
}
