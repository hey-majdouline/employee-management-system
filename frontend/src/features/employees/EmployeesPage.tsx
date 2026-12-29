import { useMemo, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { api } from '../../shared/api/client';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
  Pagination,
  StatusBadge,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { EMPLOYEE_STATUS, fmtDate, fmtMoney } from '../../shared/lib/format';
import type {
  DepartmentResponse,
  EmployeeResponse,
  EmployeeStatus,
  PageResponse,
} from '../../types/api';

const PAGE_SIZE = 10;

export function EmployeesPage() {
  const { hasPerm } = useAuth();
  const navigate = useNavigate();
  const readAll = hasPerm('employee:read:all');
  const canManage = hasPerm('employee:manage');

  const [search, setSearch] = useState('');
  const [appliedSearch, setAppliedSearch] = useState('');
  const [departmentId, setDepartmentId] = useState('');
  const [status, setStatus] = useState<string>('ACTIVE');
  const [page, setPage] = useState(0);
  const [teamSearch, setTeamSearch] = useState('');

  const departmentsState = useApi<DepartmentResponse[]>(
    () =>
      readAll
        ? api.get<DepartmentResponse[]>('/departments').then((r) => r.data)
        : Promise.resolve([]),
    [readAll],
  );

  const listState = useApi<PageResponse<EmployeeResponse>>(
    () =>
      readAll
        ? api
            .get<PageResponse<EmployeeResponse>>('/employees', {
              params: {
                page,
                size: PAGE_SIZE,
                search: appliedSearch || undefined,
                departmentId: departmentId || undefined,
                status: status || undefined,
              },
            })
            .then((r) => r.data)
        : Promise.resolve({ content: [], page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0 }),
    [readAll, page, appliedSearch, departmentId, status],
  );

  const teamState = useApi<EmployeeResponse[]>(
    () => (readAll ? Promise.resolve([]) : api.get<EmployeeResponse[]>('/employees/team').then((r) => r.data)),
    [readAll],
  );

  const teamMembers = useMemo(() => {
    const rows = teamState.data ?? [];
    const term = teamSearch.trim().toLowerCase();
    if (!term) return rows;
    return rows.filter(
      (e) =>
        e.fullName.toLowerCase().includes(term) ||
        e.email.toLowerCase().includes(term) ||
        e.employeeNumber.toLowerCase().includes(term) ||
        e.departmentName.toLowerCase().includes(term) ||
        e.positionTitle.toLowerCase().includes(term),
    );
  }, [teamState.data, teamSearch]);

  const applySearch = () => {
    setAppliedSearch(search.trim());
    setPage(0);
  };

  const resetFilters = () => {
    setSearch('');
    setAppliedSearch('');
    setDepartmentId('');
    setStatus('ACTIVE');
    setPage(0);
  };

  const header = (
    <PageHeader
      title={readAll ? 'Employés' : 'Mon équipe'}
      subtitle={
        readAll
          ? 'Gérez les dossiers des employés : création, modification, archivage et réactivation.'
          : 'Consultez les membres de votre équipe et leurs informations professionnelles.'
      }
      actions={
        canManage ? (
          <Link to="/employees/new" className="btn btn-primary">
            ＋ Nouvel employé
          </Link>
        ) : undefined
      }
    />
  );

  if (!readAll) {
    return (
      <div className="stack">
        {header}
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Membres de mon équipe</div>
              <div className="card__subtitle">
                {teamState.data ? `${teamMembers.length} membre(s)` : 'Chargement…'}
              </div>
            </div>
            <input
              type="search"
              placeholder="Rechercher un membre…"
              value={teamSearch}
              onChange={(event) => setTeamSearch(event.target.value)}
              style={{ width: 240 }}
              aria-label="Rechercher un membre de l’équipe"
            />
          </div>
          {teamState.loading && !teamState.data ? (
            <LoadingBlock label="Chargement de votre équipe…" />
          ) : teamState.error ? (
            <div className="card__body">
              <ErrorAlert error={teamState.error} />
            </div>
          ) : teamMembers.length === 0 ? (
            <EmptyState icon="users" title="Aucun membre dans votre équipe">
              Les employés dont vous êtes le manager apparaîtront ici.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Matricule</th>
                    <th>Nom complet</th>
                    <th>Poste</th>
                    <th>Département</th>
                    <th>Embauche</th>
                    <th>Statut</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {teamMembers.map((employee) => (
                    <tr key={employee.id}>
                      <td className="mono">{employee.employeeNumber}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{employee.fullName}</div>
                        <div className="small muted">{employee.email}</div>
                      </td>
                      <td>{employee.positionTitle}</td>
                      <td>{employee.departmentName}</td>
                      <td>{fmtDate(employee.hireDate)}</td>
                      <td>
                        <StatusBadge meta={EMPLOYEE_STATUS[employee.status]} />
                      </td>
                      <td className="actions">
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          onClick={() => navigate(`/employees/${employee.id}`)}
                        >
                          Consulter
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    );
  }

  const data = listState.data;

  return (
    <div className="stack">
      {header}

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
              placeholder="Nom, matricule, e-mail…"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              style={{ minWidth: 220, flex: '1 1 220px' }}
              aria-label="Rechercher un employé"
            />
            <select
              aria-label="Département"
              value={departmentId}
              onChange={(event) => {
                setDepartmentId(event.target.value);
                setPage(0);
              }}
              style={{ width: 200 }}
            >
              <option value="">Tous les départements</option>
              {(departmentsState.data ?? []).map((dept) => (
                <option key={dept.id} value={dept.id}>
                  {dept.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Statut"
              value={status}
              onChange={(event) => {
                setStatus(event.target.value);
                setPage(0);
              }}
              style={{ width: 150 }}
            >
              <option value="ACTIVE">Actifs</option>
              <option value="ARCHIVED">Archivés</option>
              <option value="">Tous les statuts</option>
            </select>
            <button type="submit" className="btn btn-primary">
              Rechercher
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
            <div className="card__title">Répertoire du personnel</div>
            <div className="card__subtitle">
              {data ? `${data.totalElements} employé(s)` : 'Chargement…'}
              {appliedSearch ? ` · recherche « ${appliedSearch} »` : ''}
            </div>
          </div>
        </div>

        {listState.loading && !data ? (
          <LoadingBlock label="Chargement des employés…" />
        ) : listState.error ? (
          <div className="card__body">
            <ErrorAlert error={listState.error} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState icon="users" title="Aucun employé trouvé">
            Modifiez les critères de recherche ou créez un nouvel employé.
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Matricule</th>
                    <th>Employé</th>
                    <th>Poste / Département</th>
                    <th>Manager</th>
                    <th>Embauche</th>
                    <th>Salaire de base</th>
                    <th>Statut</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((employee) => (
                    <tr key={employee.id}>
                      <td className="mono">{employee.employeeNumber}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{employee.fullName}</div>
                        <div className="small muted">{employee.email}</div>
                      </td>
                      <td>
                        <div>{employee.positionTitle}</div>
                        <div className="small muted">{employee.departmentName}</div>
                      </td>
                      <td>{employee.managerName ?? <span className="muted">—</span>}</td>
                      <td>{fmtDate(employee.hireDate)}</td>
                      <td>{fmtMoney(employee.baseSalary)}</td>
                      <td>
                        <StatusBadge meta={EMPLOYEE_STATUS[employee.status as EmployeeStatus]} />
                      </td>
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          <Link to={`/employees/${employee.id}`} className="btn btn-secondary btn-sm">
                            Consulter
                          </Link>
                          {canManage && (
                            <Link to={`/employees/${employee.id}/edit`} className="btn btn-ghost btn-sm">
                              Modifier
                            </Link>
                          )}
                        </div>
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
    </div>
  );
}
