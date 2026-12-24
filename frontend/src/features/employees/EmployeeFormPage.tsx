import { useEffect, useMemo, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
  TempPasswordDialog,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { todayIso } from '../../shared/lib/format';
import type {
  CreatedEmployeeResponse,
  DepartmentResponse,
  EmployeeResponse,
  PageResponse,
  PositionResponse,
} from '../../types/api';

interface EmployeeFormState {
  email: string;
  roleCode: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  placeOfBirth: string;
  nationality: string;
  gender: string;
  phone: string;
  personalEmail: string;
  address: string;
  city: string;
  postalCode: string;
  hireDate: string;
  endDate: string;
  departmentId: string;
  positionId: string;
  managerId: string;
  baseSalary: string;
}

const EMPTY_FORM: EmployeeFormState = {
  email: '',
  roleCode: 'EMPLOYEE',
  firstName: '',
  lastName: '',
  dateOfBirth: '',
  placeOfBirth: '',
  nationality: '',
  gender: '',
  phone: '',
  personalEmail: '',
  address: '',
  city: '',
  postalCode: '',
  hireDate: todayIso(),
  endDate: '',
  departmentId: '',
  positionId: '',
  managerId: '',
  baseSalary: '',
};

function trimOrNull(value: string): string | null {
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : null;
}

function toPayload(form: EmployeeFormState) {
  return {
    firstName: form.firstName.trim(),
    lastName: form.lastName.trim(),
    dateOfBirth: form.dateOfBirth || null,
    placeOfBirth: trimOrNull(form.placeOfBirth),
    nationality: trimOrNull(form.nationality),
    gender: form.gender || null,
    phone: trimOrNull(form.phone),
    personalEmail: trimOrNull(form.personalEmail),
    address: trimOrNull(form.address),
    city: trimOrNull(form.city),
    postalCode: trimOrNull(form.postalCode),
    hireDate: form.hireDate,
    endDate: form.endDate || null,
    departmentId: Number(form.departmentId),
    positionId: Number(form.positionId),
    managerId: form.managerId ? Number(form.managerId) : null,
    baseSalary: form.baseSalary.trim() === '' ? null : Number(form.baseSalary),
  };
}

export function EmployeeFormPage() {
  const { id } = useParams<{ id: string }>();
  const editing = id != null;
  const employeeId = editing ? Number(id) : null;
  const navigate = useNavigate();
  const { hasPerm } = useAuth();
  const canManage = hasPerm('employee:manage');

  const [form, setForm] = useState<EmployeeFormState>(EMPTY_FORM);
  const [loaded, setLoaded] = useState(!editing);
  const [loadError, setLoadError] = useState<ApiErrorInfo | null>(null);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [busy, setBusy] = useState(false);
  const [touched, setTouched] = useState(false);
  const [created, setCreated] = useState<CreatedEmployeeResponse | null>(null);

  const departmentsState = useApi<DepartmentResponse[]>(
    () => api.get<DepartmentResponse[]>('/departments').then((r) => r.data),
    [],
  );
  const positionsState = useApi<PositionResponse[]>(
    () => api.get<PositionResponse[]>('/positions').then((r) => r.data),
    [],
  );
  const managersState = useApi<PageResponse<EmployeeResponse>>(
    () =>
      api
        .get<PageResponse<EmployeeResponse>>('/employees', { params: { status: 'ACTIVE', page: 0, size: 100 } })
        .then((r) => r.data),
    [],
  );

  useEffect(() => {
    if (!editing || employeeId == null || Number.isNaN(employeeId)) return;
    let cancelled = false;
    setLoaded(false);
    setLoadError(null);
    api
      .get<EmployeeResponse>(`/employees/${employeeId}`)
      .then((response) => {
        if (cancelled) return;
        const e = response.data;
        setForm({
          email: e.email,
          roleCode: '',
          firstName: e.firstName,
          lastName: e.lastName,
          dateOfBirth: e.dateOfBirth ?? '',
          placeOfBirth: e.placeOfBirth ?? '',
          nationality: e.nationality ?? '',
          gender: e.gender ?? '',
          phone: e.phone ?? '',
          personalEmail: e.personalEmail ?? '',
          address: e.address ?? '',
          city: e.city ?? '',
          postalCode: e.postalCode ?? '',
          hireDate: e.hireDate,
          endDate: e.endDate ?? '',
          departmentId: String(e.departmentId),
          positionId: String(e.positionId),
          managerId: e.managerId != null ? String(e.managerId) : '',
          baseSalary: e.baseSalary != null ? String(Number(e.baseSalary)) : '',
        });
        setLoaded(true);
      })
      .catch((err) => {
        if (!cancelled) setLoadError(toApiError(err));
      });
    return () => {
      cancelled = true;
    };
  }, [editing, employeeId]);

  const managers = useMemo(
    () => (managersState.data?.content ?? []).filter((m) => m.id !== employeeId),
    [managersState.data, employeeId],
  );

  const set = (key: keyof EmployeeFormState) => (event: { target: { value: string } }) => {
    setForm((previous) => ({ ...previous, [key]: event.target.value }));
  };

  if (!canManage) {
    return (
      <EmptyState icon="🔒" title="Accès refusé">
        La gestion des employés nécessite la permission <span className="mono">employee:manage</span>.
      </EmptyState>
    );
  }

  if (editing && !loaded && !loadError) {
    return <LoadingBlock label="Chargement du dossier employé…" />;
  }
  if (loadError) {
    return (
      <div className="stack">
        <ErrorAlert error={loadError} />
        <div>
          <Link to="/employees" className="btn btn-secondary">
            ← Retour au répertoire
          </Link>
        </div>
      </div>
    );
  }

  const missing =
    touched &&
    (!form.firstName.trim() ||
      !form.lastName.trim() ||
      !form.departmentId ||
      !form.positionId ||
      !form.hireDate ||
      (!editing && (!form.email.trim() || !form.roleCode)));
  const emailInvalid = touched && !editing && form.email.trim().length > 0 && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email.trim());
  const datesInvalid = touched && form.endDate && form.hireDate && form.endDate < form.hireDate;
  const salaryInvalid = touched && form.baseSalary.trim() !== '' && Number(form.baseSalary) < 0;

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (
      !form.firstName.trim() ||
      !form.lastName.trim() ||
      !form.departmentId ||
      !form.positionId ||
      !form.hireDate ||
      (!editing && (!form.email.trim() || !form.roleCode)) ||
      emailInvalid ||
      datesInvalid ||
      salaryInvalid
    ) {
      return;
    }
    setBusy(true);
    setError(null);
    const payload = toPayload(form);
    try {
      if (editing && employeeId != null) {
        await api.put(`/employees/${employeeId}`, payload);
        navigate(`/employees/${employeeId}`, { replace: true });
      } else {
        const response = await api.post<CreatedEmployeeResponse>('/employees', {
          ...payload,
          email: form.email.trim(),
          roleCode: form.roleCode,
        });
        setCreated(response.data);
      }
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title={editing ? 'Modifier un employé' : 'Nouvel employé'}
        subtitle={
          editing
            ? 'Mettez à jour les informations professionnelles et personnelles du collaborateur.'
            : 'Créer le dossier de l’employé et son compte utilisateur (un mot de passe temporaire sera généré).'
        }
        actions={
          <Link to={editing && employeeId != null ? `/employees/${employeeId}` : '/employees'} className="btn btn-secondary">
            ← Annuler
          </Link>
        }
      />

      {error && <ErrorAlert error={error} />}

      <form onSubmit={handleSubmit} noValidate className="stack">
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Compte utilisateur</div>
              <div className="card__subtitle">
                {editing
                  ? 'L’e-mail professionnel et le rôle applicatif ne sont pas modifiables depuis cet écran.'
                  : 'L’employé se connectera avec cet e-mail et changera son mot de passe à la première connexion.'}
              </div>
            </div>
          </div>
          <div className="card__body">
            <div className="form-grid">
              <div className="field">
                <label htmlFor="emp-email">E-mail professionnel *</label>
                <input
                  id="emp-email"
                  type="email"
                  value={form.email}
                  onChange={set('email')}
                  disabled={editing}
                  placeholder="prenom.nom@entreprise.tn"
                  required
                />
                {emailInvalid && <span className="field__error">Format d’e-mail invalide.</span>}
                {touched && !editing && !form.email.trim() && (
                  <span className="field__error">L’e-mail professionnel est obligatoire.</span>
                )}
              </div>
              <div className="field">
                <label htmlFor="emp-role">Rôle applicatif *</label>
                <select id="emp-role" value={form.roleCode} onChange={set('roleCode')} disabled={editing} required>
                  <option value="EMPLOYEE">Employé</option>
                  <option value="MANAGER">Manager</option>
                  <option value="HR_MANAGER">Responsable RH</option>
                </select>
                <span className="field__hint">
                  {editing
                    ? 'Le rôle se modifie depuis Administration → Utilisateurs (réservé aux administrateurs).'
                    : 'Le rôle détermine les permissions et les tableaux de bord accessibles.'}
                </span>
              </div>
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Identité</div>
          </div>
          <div className="card__body">
            <div className="form-grid">
              <div className="field">
                <label htmlFor="emp-firstname">Prénom *</label>
                <input id="emp-firstname" value={form.firstName} onChange={set('firstName')} maxLength={100} required />
                {touched && !form.firstName.trim() && <span className="field__error">Le prénom est obligatoire.</span>}
              </div>
              <div className="field">
                <label htmlFor="emp-lastname">Nom *</label>
                <input id="emp-lastname" value={form.lastName} onChange={set('lastName')} maxLength={100} required />
                {touched && !form.lastName.trim() && <span className="field__error">Le nom est obligatoire.</span>}
              </div>
              <div className="field">
                <label htmlFor="emp-dob">Date de naissance</label>
                <input id="emp-dob" type="date" value={form.dateOfBirth} onChange={set('dateOfBirth')} />
              </div>
              <div className="field">
                <label htmlFor="emp-pob">Lieu de naissance</label>
                <input id="emp-pob" value={form.placeOfBirth} onChange={set('placeOfBirth')} maxLength={100} />
              </div>
              <div className="field">
                <label htmlFor="emp-nationality">Nationalité</label>
                <input id="emp-nationality" value={form.nationality} onChange={set('nationality')} maxLength={60} />
              </div>
              <div className="field">
                <label htmlFor="emp-gender">Genre</label>
                <select id="emp-gender" value={form.gender} onChange={set('gender')}>
                  <option value="">Non précisé</option>
                  <option value="MALE">Homme</option>
                  <option value="FEMALE">Femme</option>
                  <option value="UNSPECIFIED">Autre / non précisé</option>
                </select>
              </div>
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Coordonnées personnelles</div>
          </div>
          <div className="card__body">
            <div className="form-grid">
              <div className="field">
                <label htmlFor="emp-phone">Téléphone</label>
                <input id="emp-phone" value={form.phone} onChange={set('phone')} maxLength={30} />
              </div>
              <div className="field">
                <label htmlFor="emp-personal-email">E-mail personnel</label>
                <input
                  id="emp-personal-email"
                  type="email"
                  value={form.personalEmail}
                  onChange={set('personalEmail')}
                />
              </div>
              <div className="field span-2">
                <label htmlFor="emp-address">Adresse</label>
                <input id="emp-address" value={form.address} onChange={set('address')} maxLength={255} />
              </div>
              <div className="field">
                <label htmlFor="emp-city">Ville</label>
                <input id="emp-city" value={form.city} onChange={set('city')} maxLength={100} />
              </div>
              <div className="field">
                <label htmlFor="emp-postal">Code postal</label>
                <input id="emp-postal" value={form.postalCode} onChange={set('postalCode')} maxLength={20} />
              </div>
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Situation professionnelle</div>
          </div>
          <div className="card__body stack-sm">
            <div className="form-grid">
              <div className="field">
                <label htmlFor="emp-department">Département *</label>
                <select id="emp-department" value={form.departmentId} onChange={set('departmentId')} required>
                  <option value="">— Choisir —</option>
                  {(departmentsState.data ?? []).map((dept) => (
                    <option key={dept.id} value={dept.id} disabled={!dept.active && String(dept.id) !== form.departmentId}>
                      {dept.name} {dept.active ? '' : '(inactif)'}
                    </option>
                  ))}
                </select>
                {touched && !form.departmentId && <span className="field__error">Le département est obligatoire.</span>}
              </div>
              <div className="field">
                <label htmlFor="emp-position">Poste *</label>
                <select id="emp-position" value={form.positionId} onChange={set('positionId')} required>
                  <option value="">— Choisir —</option>
                  {(positionsState.data ?? []).map((pos) => (
                    <option key={pos.id} value={pos.id} disabled={!pos.active && String(pos.id) !== form.positionId}>
                      {pos.title} {pos.active ? '' : '(inactif)'}
                    </option>
                  ))}
                </select>
                {touched && !form.positionId && <span className="field__error">Le poste est obligatoire.</span>}
              </div>
              <div className="field">
                <label htmlFor="emp-manager">Manager</label>
                <select id="emp-manager" value={form.managerId} onChange={set('managerId')}>
                  <option value="">Aucun manager (validation RH directe)</option>
                  {managers.map((manager) => (
                    <option key={manager.id} value={manager.id}>
                      {manager.fullName} — {manager.positionTitle}
                    </option>
                  ))}
                </select>
                <span className="field__hint">
                  Sans manager, les demandes de congé sont transmises directement au service RH.
                </span>
              </div>
              <div className="field">
                <label htmlFor="emp-salary">Salaire de base (TND)</label>
                <input
                  id="emp-salary"
                  type="number"
                  min={0}
                  step="0.01"
                  value={form.baseSalary}
                  onChange={set('baseSalary')}
                  placeholder="Ex. 2500"
                />
                {salaryInvalid && <span className="field__error">Le salaire doit être positif ou nul.</span>}
              </div>
              <div className="field">
                <label htmlFor="emp-hire">Date d’embauche *</label>
                <input id="emp-hire" type="date" value={form.hireDate} onChange={set('hireDate')} required />
              </div>
              <div className="field">
                <label htmlFor="emp-end">Date de fin (si applicable)</label>
                <input id="emp-end" type="date" value={form.endDate} onChange={set('endDate')} />
                {datesInvalid && <span className="field__error">La date de fin doit être ≥ à la date d’embauche.</span>}
              </div>
            </div>
            {missing && (
              <Alert tone="warning">Veuillez compléter tous les champs obligatoires signalés par une erreur.</Alert>
            )}
          </div>
        </div>

        <div className="row" style={{ justifyContent: 'flex-end' }}>
          <Link to={editing && employeeId != null ? `/employees/${employeeId}` : '/employees'} className="btn btn-secondary">
            Annuler
          </Link>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? 'Enregistrement…' : editing ? 'Enregistrer les modifications' : 'Créer l’employé'}
          </button>
        </div>
      </form>

      <TempPasswordDialog
        open={created != null}
        title="Employé créé avec succès"
        password={created?.temporaryPassword ?? ''}
        message={
          created
            ? `${created.message} Employé : ${created.employee.fullName} (${created.employee.employeeNumber}) — ${created.employee.email}.`
            : undefined
        }
        onClose={() => {
          setCreated(null);
          navigate(`/employees/${created?.employee.id ?? ''}`, { replace: true });
        }}
      />
    </div>
  );
}
