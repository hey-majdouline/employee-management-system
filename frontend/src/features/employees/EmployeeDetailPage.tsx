import { useState, type ReactNode } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../shared/api/client';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon } from '../../shared/components/Icon';
import {
  Alert,
  Badge,
  ConfirmDialog,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
  StatusBadge,
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import { EMPLOYEE_STATUS, fmtDate, fmtDateTime, fmtMoney, GENDER_LABELS, initials } from '../../shared/lib/format';
import type { EmployeeResponse } from '../../types/api';

function DetailRow({ label, value }: { label: string; value: ReactNode }) {
  return (
    <>
      <dt>{label}</dt>
      <dd>{value ?? '—'}</dd>
    </>
  );
}

export function EmployeeDetailPage() {
  const { id } = useParams<{ id: string }>();
  const employeeId = Number(id);
  const navigate = useNavigate();
  const { hasPerm } = useAuth();
  const canManage = hasPerm('employee:manage');
  const [success, setSuccess] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<'archive' | 'reactivate' | null>(null);

  const state = useApi<EmployeeResponse>(
    () => {
      if (!Number.isFinite(employeeId)) return Promise.reject(new Error('Identifiant invalide'));
      return api.get<EmployeeResponse>(`/employees/${employeeId}`).then((r) => r.data);
    },
    [employeeId],
  );
  const action = useAction();

  if (state.loading && !state.data) return <LoadingBlock label="Chargement du dossier employé…" />;
  if (state.error) {
    return (
      <div className="stack">
        <ErrorAlert error={state.error} />
        <div>
          <Link to="/employees" className="btn btn-secondary">
            ← Retour au répertoire
          </Link>
        </div>
      </div>
    );
  }
  const employee = state.data;
  if (!employee) return null;

  const isArchived = employee.status === 'ARCHIVED';

  const doArchive = async () => {
    const result = await action.run(() =>
      api.patch<EmployeeResponse>(`/employees/${employee.id}/archive`).then((r) => r.data),
    );
    if (result) {
      setConfirm(null);
      state.setData(result);
      setSuccess(
        'Employé archivé : son compte a été désactivé et ses sessions révoquées. Il reste consultable dans le répertoire (filtre « Archivés »).',
      );
    }
  };

  const doReactivate = async () => {
    const result = await action.run(() =>
      api.patch<EmployeeResponse>(`/employees/${employee.id}/reactivate`).then((r) => r.data),
    );
    if (result) {
      setConfirm(null);
      state.setData(result);
      setSuccess('Employé réactivé : son compte utilisateur est de nouveau actif.');
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title={employee.fullName}
        subtitle={
          <span className="row" style={{ gap: 8 }}>
            <span className="mono">{employee.employeeNumber}</span>
            <span>·</span>
            <span>{employee.positionTitle}</span>
            <span>·</span>
            <span>{employee.departmentName}</span>
          </span>
        }
        actions={
          <>
            <Link to="/employees" className="btn btn-ghost">
              ← Répertoire
            </Link>
            {canManage && (
              <Link to={`/employees/${employee.id}/edit`} className="btn btn-primary">
                <Icon name="edit" size={15} /> Modifier
              </Link>
            )}
            {canManage && !isArchived && (
              <button
                type="button"
                className="btn btn-danger"
                onClick={() => {
                  action.setError(null);
                  setConfirm('archive');
                }}
              >
                Archiver
              </button>
            )}
            {canManage && isArchived && (
              <button
                type="button"
                className="btn btn-success"
                onClick={() => {
                  action.setError(null);
                  setConfirm('reactivate');
                }}
              >
                Réactiver
              </button>
            )}
          </>
        }
      />

      {success && <Alert tone="success">{success}</Alert>}
      {isArchived && (
        <Alert tone="warning">
          Cet employé est <strong>archivé</strong> depuis le {fmtDateTime(employee.archivedAt)}. Son compte utilisateur
          est désactivé : il ne peut plus se connecter ni pointer. Seuls les documents de type « Certificat de travail »
          peuvent lui être délivrés.
        </Alert>
      )}

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div className="row" style={{ gap: 12 }}>
              <span className="avatar" style={{ width: 46, height: 46, fontSize: '1rem' }}>
                {initials(employee.fullName)}
              </span>
              <div>
                <div className="card__title">Identité & coordonnées</div>
                <div className="card__subtitle">{employee.email}</div>
              </div>
            </div>
            <StatusBadge meta={EMPLOYEE_STATUS[employee.status]} />
          </div>
          <div className="card__body">
            <dl className="kv">
              <DetailRow label="Prénom" value={employee.firstName} />
              <DetailRow label="Nom" value={employee.lastName} />
              <DetailRow label="Date de naissance" value={fmtDate(employee.dateOfBirth)} />
              <DetailRow label="Lieu de naissance" value={employee.placeOfBirth ?? '—'} />
              <DetailRow label="Nationalité" value={employee.nationality ?? '—'} />
              <DetailRow
                label="Genre"
                value={employee.gender ? GENDER_LABELS[employee.gender] ?? employee.gender : '—'}
              />
              <DetailRow label="Téléphone" value={employee.phone ?? '—'} />
              <DetailRow label="E-mail personnel" value={employee.personalEmail ?? '—'} />
              <DetailRow label="Adresse" value={employee.address ?? '—'} />
              <DetailRow label="Ville" value={employee.city ?? '—'} />
              <DetailRow label="Code postal" value={employee.postalCode ?? '—'} />
            </dl>
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Situation professionnelle</div>
              <div className="card__subtitle">Poste, rattachement et rémunération</div>
            </div>
            <Badge tone="primary">{employee.employeeNumber}</Badge>
          </div>
          <div className="card__body">
            <dl className="kv">
              <DetailRow label="Poste" value={employee.positionTitle} />
              <DetailRow label="Département" value={employee.departmentName} />
              <DetailRow
                label="Manager"
                value={
                  employee.managerId ? (
                    <Link to={`/employees/${employee.managerId}`} className="link">
                      {employee.managerName ?? `#${employee.managerId}`}
                    </Link>
                  ) : (
                    'Aucun (validation RH directe)'
                  )
                }
              />
              <DetailRow label="Date d’embauche" value={fmtDate(employee.hireDate)} />
              <DetailRow label="Date de fin" value={employee.endDate ? fmtDate(employee.endDate) : '—'} />
              <DetailRow label="Salaire de base" value={fmtMoney(employee.baseSalary)} />
              <DetailRow label="Statut" value={<StatusBadge meta={EMPLOYEE_STATUS[employee.status]} />} />
              <DetailRow label="Compte créé le" value={fmtDateTime(employee.createdAt)} />
              <DetailRow label="Archivé le" value={employee.archivedAt ? fmtDateTime(employee.archivedAt) : '—'} />
            </dl>
            <div className="row" style={{ marginTop: 16, flexWrap: 'wrap' }}>
              {hasPerm('leave:read:all') && (
                <Link to="/leave/approvals" className="btn btn-ghost btn-sm">
                  Voir les congés de l’équipe →
                </Link>
              )}
              {hasPerm('attendance:read:all') && (
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => navigate('/attendance/team')}>
                  Suivi des présences →
                </button>
              )}
            </div>
          </div>
        </div>
      </div>

      <ConfirmDialog
        open={confirm === 'archive'}
        title="Archiver l’employé"
        message={
          <>
            Souhaitez-vous vraiment archiver <strong>{employee.fullName}</strong> ({employee.employeeNumber}) ?
            <ul style={{ margin: '10px 0 0', paddingLeft: 20 }}>
              <li>Le compte utilisateur est désactivé et ses sessions sont révoquées.</li>
              <li>La date de fin est fixée au jour même si elle est absente ou future.</li>
              <li>Le dossier reste consultable et peut être réactivé.</li>
            </ul>
          </>
        }
        confirmLabel="Archiver l’employé"
        tone="danger"
        busy={action.busy}
        error={action.error}
        onClose={() => {
          if (!action.busy) setConfirm(null);
        }}
        onConfirm={doArchive}
      />

      <ConfirmDialog
        open={confirm === 'reactivate'}
        title="Réactiver l’employé"
        message={
          <>
            Souhaitez-vous vraiment réactiver <strong>{employee.fullName}</strong> ? Son compte utilisateur sera de
            nouveau actif et la date de fin sera effacée.
          </>
        }
        confirmLabel="Réactiver l’employé"
        tone="success"
        busy={action.busy}
        error={action.error}
        onClose={() => {
          if (!action.busy) setConfirm(null);
        }}
        onConfirm={doReactivate}
      />
    </div>
  );
}
