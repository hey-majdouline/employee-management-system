import { useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import {
  Badge,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { fmtDateTime } from '../../shared/lib/format';
import type { AuditLogResponse, PageResponse } from '../../types/api';

const PAGE_SIZE = 20;

function prettyJson(value: string | null): string {
  if (!value) return '—';
  try {
    return JSON.stringify(JSON.parse(value), null, 2);
  } catch {
    return value;
  }
}

function actionTone(action: string): 'success' | 'danger' | 'warning' | 'info' | 'neutral' | 'primary' {
  if (/(CREATED|APPROVED|ENABLED|REACTIVATED)$/.test(action)) return 'success';
  if (/(REJECTED|CANCEL|DISABLED|ARCHIVED|DELETED|FAILED|LOCKED)/.test(action)) return 'danger';
  if (/(UPDATED|RESET|CORRECTED)/.test(action)) return 'warning';
  if (/(LOGIN|LOGOUT)/.test(action)) return 'info';
  return 'neutral';
}

export function AuditPage() {
  const [search, setSearch] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [entityType, setEntityType] = useState('');
  const [appliedEntityType, setAppliedEntityType] = useState('');
  const [actorUserId, setActorUserId] = useState('');
  const [appliedActor, setAppliedActor] = useState('');
  const [page, setPage] = useState(0);
  const [detail, setDetail] = useState<AuditLogResponse | null>(null);

  const state = useApi<PageResponse<AuditLogResponse>>(
    () =>
      api
        .get<PageResponse<AuditLogResponse>>('/audit-logs', {
          params: {
            page,
            size: PAGE_SIZE,
            action: appliedSearch || undefined,
            entityType: appliedEntityType || undefined,
            actorUserId: appliedActor ? Number(appliedActor) : undefined,
          },
        })
        .then((r) => r.data),
    [page, appliedSearch, appliedEntityType, appliedActor],
  );

  const data = state.data;
  const entityTypes = useMemo(
    () => ['User', 'Role', 'Employee', 'Department', 'Position', 'PublicHoliday', 'LeaveRequest', 'LeaveBalance', 'LeaveType', 'AttendanceRecord', 'Absence', 'DocumentRequest', 'AppSetting'],
    [],
  );

  const submitFilters = (event: FormEvent) => {
    event.preventDefault();
    setAppliedSearch(search.trim());
    setAppliedEntityType(entityType);
    setAppliedActor(actorUserId.trim());
    setPage(0);
  };

  const resetFilters = () => {
    setSearch('');
    setAppliedSearch('');
    setEntityType('');
    setAppliedEntityType('');
    setActorUserId('');
    setAppliedActor('');
    setPage(0);
  };

  return (
    <div className="stack">
      <PageHeader
        title="Journal d’audit"
        subtitle="Traçabilité des actions sensibles : authentification, comptes, employés, congés, pointages, documents et paramètres. Les valeurs sensibles sont masquées."
      />

      <div className="card">
        <div className="card__body" style={{ paddingBottom: 12 }}>
          <form className="row" style={{ flexWrap: 'wrap', gap: 10, alignItems: 'flex-end' }} onSubmit={submitFilters}>
            <div className="field" style={{ flex: '1 1 200px', minWidth: 180 }}>
              <label htmlFor="audit-action">Action</label>
              <input
                id="audit-action"
                type="search"
                placeholder="Ex. LOGIN_SUCCESS, LEAVE_ …"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
              />
            </div>
            <div className="field" style={{ width: 200 }}>
              <label htmlFor="audit-entity">Entité</label>
              <select id="audit-entity" value={entityType} onChange={(event) => setEntityType(event.target.value)}>
                <option value="">Toutes les entités</option>
                {entityTypes.map((entity) => (
                  <option key={entity} value={entity}>
                    {entity}
                  </option>
                ))}
              </select>
            </div>
            <div className="field" style={{ width: 150 }}>
              <label htmlFor="audit-actor">ID acteur</label>
              <input
                id="audit-actor"
                type="number"
                min={1}
                value={actorUserId}
                placeholder="Ex. 1"
                onChange={(event) => setActorUserId(event.target.value)}
              />
            </div>
            <button type="submit" className="btn btn-primary">
              Filtrer
            </button>
            <button type="button" className="btn btn-ghost" onClick={resetFilters}>
              Réinitialiser
            </button>
          </form>
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Événements</div>
            <div className="card__subtitle">
              {data ? `${data.totalElements} événement(s), du plus récent au plus ancien` : 'Chargement…'}
              {appliedSearch ? ` · action contenant « ${appliedSearch} »` : ''}
            </div>
          </div>
        </div>

        {state.loading && !data ? (
          <LoadingBlock label="Chargement du journal d’audit…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState icon="scroll" title="Aucun événement d’audit">
            Aucune entrée ne correspond à ces critères.
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Date & heure</th>
                    <th>Acteur</th>
                    <th>Action</th>
                    <th>Entité</th>
                    <th>Réf.</th>
                    <th>Adresse IP</th>
                    <th className="actions">Détails</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((log) => (
                    <tr key={log.id}>
                      <td style={{ whiteSpace: 'nowrap' }}>{fmtDateTime(log.createdAt)}</td>
                      <td>
                        {log.actorEmail ?? <span className="muted">Système</span>}
                        {log.actorUserId != null && <div className="small muted">#{log.actorUserId}</div>}
                      </td>
                      <td>
                        <Badge tone={actionTone(log.action)}>{log.action}</Badge>
                      </td>
                      <td>{log.entityType ?? <span className="muted">—</span>}</td>
                      <td>{log.entityId != null ? <span className="mono">#{log.entityId}</span> : <span className="muted">—</span>}</td>
                      <td className="mono small">{log.ipAddress ?? '—'}</td>
                      <td className="actions">
                        {(log.oldValue || log.newValue) ? (
                          <button type="button" className="btn btn-secondary btn-sm" onClick={() => setDetail(log)}>
                            Voir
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

      <Modal
        open={detail != null}
        title="Détail de l’événement"
        onClose={() => setDetail(null)}
        wide
        footer={
          <button type="button" className="btn btn-secondary" onClick={() => setDetail(null)}>
            Fermer
          </button>
        }
      >
        {detail && (
          <div className="stack-sm">
            <dl className="kv">
              <dt>Date & heure</dt>
              <dd>{fmtDateTime(detail.createdAt)}</dd>
              <dt>Acteur</dt>
              <dd>
                {detail.actorEmail ?? 'Système'} {detail.actorUserId != null ? `(#${detail.actorUserId})` : ''}
              </dd>
              <dt>Action</dt>
              <dd>
                <Badge tone={actionTone(detail.action)}>{detail.action}</Badge>
              </dd>
              <dt>Entité</dt>
              <dd>
                {detail.entityType ?? '—'}
                {detail.entityId != null ? ` #${detail.entityId}` : ''}
              </dd>
              <dt>Adresse IP</dt>
              <dd className="mono">{detail.ipAddress ?? '—'}</dd>
              <dt>Navigateur / client</dt>
              <dd className="small">{detail.userAgent ?? '—'}</dd>
            </dl>
            <div className="grid grid-2">
              <div>
                <div className="small muted" style={{ fontWeight: 700, marginBottom: 6, textTransform: 'uppercase' }}>
                  Ancienne valeur
                </div>
                <pre className="code-block" style={{ whiteSpace: 'pre-wrap', margin: 0, maxHeight: 320, overflow: 'auto' }}>
                  {prettyJson(detail.oldValue)}
                </pre>
              </div>
              <div>
                <div className="small muted" style={{ fontWeight: 700, marginBottom: 6, textTransform: 'uppercase' }}>
                  Nouvelle valeur
                </div>
                <pre className="code-block" style={{ whiteSpace: 'pre-wrap', margin: 0, maxHeight: 320, overflow: 'auto' }}>
                  {prettyJson(detail.newValue)}
                </pre>
              </div>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
}
