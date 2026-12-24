import { useEffect, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import { Alert, Badge, ErrorAlert, LoadingBlock, PageHeader, StatusBadge } from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { EMPLOYEE_STATUS, fmtDate, fmtMoney, roleLabel } from '../../shared/lib/format';
import type { EmployeeResponse } from '../../types/api';

interface SelfForm {
  phone: string;
  personalEmail: string;
  address: string;
  city: string;
  postalCode: string;
  dateOfBirth: string;
  placeOfBirth: string;
  nationality: string;
  gender: string;
}

function toForm(employee: EmployeeResponse): SelfForm {
  return {
    phone: employee.phone ?? '',
    personalEmail: employee.personalEmail ?? '',
    address: employee.address ?? '',
    city: employee.city ?? '',
    postalCode: employee.postalCode ?? '',
    dateOfBirth: employee.dateOfBirth ?? '',
    placeOfBirth: employee.placeOfBirth ?? '',
    nationality: employee.nationality ?? '',
    gender: employee.gender ?? '',
  };
}

export function ProfilePage() {
  const { user, hasPerm } = useAuth();
  const state = useApi<EmployeeResponse>(() => api.get<EmployeeResponse>('/employees/me').then((r) => r.data), []);
  const [form, setForm] = useState<SelfForm | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  useEffect(() => {
    if (state.data) setForm(toForm(state.data));
  }, [state.data]);

  const set = (key: keyof SelfForm) => (event: { target: { value: string } }) => {
    setForm((previous) => (previous ? { ...previous, [key]: event.target.value } : previous));
  };

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!form) return;
    if (form.personalEmail && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.personalEmail)) {
      setError({ status: 400, message: 'Le format de l’e-mail personnel est invalide.', fieldErrors: {} });
      return;
    }
    setBusy(true);
    setError(null);
    setSuccess(null);
    try {
      const payload = {
        phone: form.phone || null,
        personalEmail: form.personalEmail || null,
        address: form.address || null,
        city: form.city || null,
        postalCode: form.postalCode || null,
        dateOfBirth: form.dateOfBirth || null,
        placeOfBirth: form.placeOfBirth || null,
        nationality: form.nationality || null,
        gender: form.gender || null,
      };
      const response = await api.patch<EmployeeResponse>('/employees/me', payload);
      state.setData(response.data);
      setSuccess('Vos informations personnelles ont été mises à jour.');
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  if (state.loading && !state.data) return <LoadingBlock label="Chargement de votre profil…" />;
  if (state.error) {
    if (state.error.status === 404) {
      return (
        <div className="stack">
          <PageHeader title="Mon profil" subtitle="Compte utilisateur" />
          <Alert tone="info">
            Votre compte (<strong>{user?.email}</strong>, rôle {roleLabel(user?.roleCode)}) n’est pas rattaché à un profil
            employé. Les informations personnelles sont gérées par le service RH.
          </Alert>
        </div>
      );
    }
    return <ErrorAlert error={state.error} />;
  }
  const employee = state.data;
  if (!employee || !form) return null;
  const canEdit = hasPerm('employee:update:self');

  return (
    <div className="stack">
      <PageHeader
        title="Mon profil"
        subtitle="Consultez vos informations et mettez à jour vos coordonnées personnelles."
        actions={<StatusBadge meta={EMPLOYEE_STATUS[employee.status]} />}
      />

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div className="card__title">Informations professionnelles</div>
            <Badge tone="primary">{employee.employeeNumber}</Badge>
          </div>
          <div className="card__body">
            <dl className="kv">
              <dt>Nom complet</dt>
              <dd>
                {employee.firstName} {employee.lastName}
              </dd>
              <dt>E-mail professionnel</dt>
              <dd>{employee.email}</dd>
              <dt>Poste</dt>
              <dd>{employee.positionTitle}</dd>
              <dt>Département</dt>
              <dd>{employee.departmentName}</dd>
              <dt>Manager</dt>
              <dd>{employee.managerName ?? '—'}</dd>
              <dt>Date d’embauche</dt>
              <dd>{fmtDate(employee.hireDate)}</dd>
              <dt>Date de fin</dt>
              <dd>{fmtDate(employee.endDate)}</dd>
              {employee.baseSalary != null && (
                <>
                  <dt>Salaire de base</dt>
                  <dd>{fmtMoney(employee.baseSalary)}</dd>
                </>
              )}
              <dt>Rôle applicatif</dt>
              <dd>{roleLabel(user?.roleCode)}</dd>
            </dl>
            <p className="small muted" style={{ marginTop: 14 }}>
              Ces informations sont gérées par le service RH. Contactez-le en cas d’erreur.
            </p>
          </div>
        </div>

        <form className="card" onSubmit={handleSubmit}>
          <div className="card__header">
            <div>
              <div className="card__title">Mes informations personnelles</div>
              <div className="card__subtitle">Champs que vous pouvez modifier vous-même</div>
            </div>
          </div>
          <div className="card__body stack">
            {error && <ErrorAlert error={error} />}
            {success && <Alert tone="success">{success}</Alert>}
            <div className="form-grid">
              <div className="field">
                <label htmlFor="profile-phone">Téléphone</label>
                <input id="profile-phone" value={form.phone} onChange={set('phone')} disabled={!canEdit} maxLength={30} />
              </div>
              <div className="field">
                <label htmlFor="profile-email">E-mail personnel</label>
                <input
                  id="profile-email"
                  type="email"
                  value={form.personalEmail}
                  onChange={set('personalEmail')}
                  disabled={!canEdit}
                />
              </div>
              <div className="field span-2">
                <label htmlFor="profile-address">Adresse</label>
                <input id="profile-address" value={form.address} onChange={set('address')} disabled={!canEdit} />
              </div>
              <div className="field">
                <label htmlFor="profile-city">Ville</label>
                <input id="profile-city" value={form.city} onChange={set('city')} disabled={!canEdit} />
              </div>
              <div className="field">
                <label htmlFor="profile-postal">Code postal</label>
                <input id="profile-postal" value={form.postalCode} onChange={set('postalCode')} disabled={!canEdit} />
              </div>
              <div className="field">
                <label htmlFor="profile-dob">Date de naissance</label>
                <input
                  id="profile-dob"
                  type="date"
                  value={form.dateOfBirth}
                  onChange={set('dateOfBirth')}
                  disabled={!canEdit}
                />
              </div>
              <div className="field">
                <label htmlFor="profile-pob">Lieu de naissance</label>
                <input id="profile-pob" value={form.placeOfBirth} onChange={set('placeOfBirth')} disabled={!canEdit} />
              </div>
              <div className="field">
                <label htmlFor="profile-nationality">Nationalité</label>
                <input
                  id="profile-nationality"
                  value={form.nationality}
                  onChange={set('nationality')}
                  disabled={!canEdit}
                />
              </div>
              <div className="field">
                <label htmlFor="profile-gender">Genre</label>
                <select id="profile-gender" value={form.gender} onChange={set('gender')} disabled={!canEdit}>
                  <option value="">Non précisé</option>
                  <option value="MALE">Homme</option>
                  <option value="FEMALE">Femme</option>
                  <option value="UNSPECIFIED">Autre / non précisé</option>
                </select>
              </div>
            </div>
            {canEdit ? (
              <div className="form-actions" style={{ marginTop: 0 }}>
                <button
                  type="button"
                  className="btn btn-secondary"
                  disabled={busy}
                  onClick={() => {
                    setForm(toForm(employee));
                    setError(null);
                    setSuccess(null);
                  }}
                >
                  Réinitialiser
                </button>
                <button type="submit" className="btn btn-primary" disabled={busy}>
                  {busy ? 'Enregistrement…' : 'Enregistrer mes informations'}
                </button>
              </div>
            ) : (
              <span className="small muted">Vous n’êtes pas autorisé à modifier vos informations.</span>
            )}
          </div>
        </form>
      </div>
    </div>
  );
}
