import { useEffect, useRef, useState, type CSSProperties } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { api } from '../../shared/api/client';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon, type IconName } from '../../shared/components/Icon';
import { Alert, EmptyState, ErrorAlert, LoadingBlock, PageHeader, StatusBadge } from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import {
  fmtDate,
  fmtDuration,
  fmtNumber,
  fmtTime,
  fmtWeekdayDate,
  LEAVE_STATUS,
  roleLabel,
  todayIso,
  type StatusMeta,
} from '../../shared/lib/format';
import type {
  GlobalDashboard,
  HrDashboard,
  LeaveStatus,
  MeDashboard,
  TeamDashboard,
} from '../../types/api';

// Palette de données alignée sur les tokens CSS (teal profond + neutres, tons sémantiques sobres).
const C = {
  primary: '#0f766e',
  info: '#0369a1',
  success: '#15803d',
  warning: '#b45309',
  danger: '#b91c1c',
  teal: '#0e7490',
  neutral: '#64748b',
} as const;

const CHART_COLORS = [C.primary, C.info, C.warning, C.success, C.danger, C.neutral, C.teal, '#7c2d12'];
const LEAVE_COLORS: Record<string, string> = {
  PENDING_MANAGER: C.warning,
  PENDING_HR: C.info,
  APPROVED: C.success,
  REJECTED_BY_MANAGER: '#c2410c',
  REJECTED_BY_HR: C.danger,
  CANCELLED: '#94a3b8',
};
const DOC_COLORS: Record<string, string> = {
  PENDING: C.warning,
  APPROVED: C.success,
  REJECTED: C.danger,
  CANCELLED: '#94a3b8',
};

// Infobulles Recharts adaptées au thème clair / sombre (tokens CSS)
const CHART_TOOLTIP_STYLE = {
  contentStyle: {
    background: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    borderRadius: 10,
    boxShadow: 'var(--shadow-md)',
    color: 'var(--color-text)',
  },
  labelStyle: { color: 'var(--color-text)', fontWeight: 600 },
  itemStyle: { color: 'var(--color-text-secondary)' },
};
const CHART_AXIS_TICK = { fontSize: 12, fill: 'var(--color-text-muted)' };

function accent(color: string): CSSProperties {
  return { '--stat-accent': color } as CSSProperties;
}

/** Compteur animé pour les KPI numériques (désactivé si prefers-reduced-motion). */
function useCountUp(target: number, duration = 550): number {
  const [value, setValue] = useState(0);
  const fromRef = useRef(0);

  useEffect(() => {
    const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches ?? false;
    // Onglet masqué / mouvement réduit : on affiche directement la valeur finale (jamais bloquée à 0).
    if (reduceMotion || document.hidden) {
      fromRef.current = target;
      setValue(target);
      return;
    }
    const from = fromRef.current;
    const delta = target - from;
    if (delta === 0) {
      setValue(target);
      return;
    }
    const start = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      const progress = Math.min(1, (now - start) / duration);
      const eased = 1 - (1 - progress) * (1 - progress);
      setValue(from + delta * eased);
      if (progress < 1) {
        frame = requestAnimationFrame(tick);
      } else {
        fromRef.current = target;
      }
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [target, duration]);

  return value;
}

function StatCard({ label, value, hint, color }: { label: string; value: string | number; hint?: string; color?: string }) {
  const numericValue = typeof value === 'number' ? value : null;
  const animated = useCountUp(numericValue ?? 0);
  const shown = numericValue === null ? value : Math.round(animated).toLocaleString('fr-FR');
  return (
    <div className="stat-card" style={accent(color ?? 'var(--color-primary-500)')}>
      <div className="stat-card__label">{label}</div>
      <div className="stat-card__value">{shown}</div>
      {hint && <div className="stat-card__hint">{hint}</div>}
    </div>
  );
}

function SectionTitle({ icon, title, subtitle }: { icon: IconName; title: string; subtitle?: string }) {
  return (
    <div className="section-title">
      <span className="section-title__icon" aria-hidden="true">
        <Icon name={icon} size={18} />
      </span>
      <div>
        <h2>{title}</h2>
        {subtitle && <div className="small muted">{subtitle}</div>}
      </div>
    </div>
  );
}

function leaveMeta(status: string): StatusMeta {
  return LEAVE_STATUS[status as LeaveStatus] ?? { label: status, tone: 'neutral' };
}

/* ============================================================
   Section « Mon espace »
   ============================================================ */

function SelfSection() {
  const { hasPerm } = useAuth();
  const navigate = useNavigate();
  const state = useApi<MeDashboard>(() => api.get<MeDashboard>('/dashboard/me').then((r) => r.data), []);
  const { busy, error: actionError, run } = useAction();

  if (state.loading && !state.data) return <LoadingBlock label="Chargement de votre espace…" />;
  if (state.error) return <ErrorAlert error={state.error} />;
  const data = state.data;
  if (!data) return null;

  const today = data.todayAttendance;
  const canCheck = hasPerm('attendance:check');

  const checkIn = async () => {
    const result = await run(() => api.post('/attendance/check-in').then((r) => r.data));
    if (result) state.reload();
  };
  const checkOut = async () => {
    const result = await run(() => api.post('/attendance/check-out').then((r) => r.data));
    if (result) state.reload();
  };

  return (
    <section className="stack">
      <SectionTitle icon="home" title="Mon espace" subtitle="Votre activité personnelle en un coup d’œil" />

      <div className="grid grid-4">
        <StatCard label="Congés en attente" value={data.pendingLeaveRequests} hint="Demandes en cours de validation" color={C.warning} />
        <StatCard label="Congés approuvés (année)" value={data.approvedLeaveRequestsThisYear} hint="Sur l’année civile en cours" color={C.success} />
        <StatCard label="Jours présents (mois)" value={data.attendanceThisMonth.presentDays} hint={`${data.attendanceThisMonth.lateDays} jour(s) avec retard`} color={C.primary} />
        <StatCard label="Temps travaillé (mois)" value={fmtDuration(Number(data.attendanceThisMonth.workedMinutes))} hint="Cumul des pointages du mois" color={C.info} />
      </div>

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Pointage du jour</div>
              <div className="card__subtitle">{fmtWeekdayDate(todayIso())}</div>
            </div>
            {today && <StatusBadge meta={{ label: today.status === 'OPEN' ? 'En poste' : today.status === 'PRESENT' ? 'Présent' : 'Incomplet', tone: today.status === 'PRESENT' ? 'success' : today.status === 'OPEN' ? 'info' : 'warning' }} />}
          </div>
          <div className="card__body stack-sm">
            <ErrorAlert error={actionError} />
            {today ? (
              <>
                <div className="row" style={{ gap: 24 }}>
                  <div>
                    <div className="small muted">Arrivée</div>
                    <div style={{ fontSize: '1.2rem', fontWeight: 700 }}>{fmtTime(today.check_in_at)}</div>
                  </div>
                  <div>
                    <div className="small muted">Départ</div>
                    <div style={{ fontSize: '1.2rem', fontWeight: 700 }}>{fmtTime(today.check_out_at)}</div>
                  </div>
                </div>
                <div className="row">
                  {today.status === 'OPEN' && canCheck && (
                    <button type="button" className="btn btn-primary" onClick={checkOut} disabled={busy}>
                      <Icon name="clock" size={16} />
                      {busy ? 'Traitement…' : 'Pointer le départ'}
                    </button>
                  )}
                  {today.status !== 'OPEN' && <span className="small muted">Journée clôturée. Vous pouvez consulter votre historique dans « Mon pointage ».</span>}
                  <Link to="/attendance" className="btn btn-ghost btn-sm">
                    Voir mon historique →
                  </Link>
                </div>
              </>
            ) : (
              <>
                <p className="muted">Aucun pointage enregistré aujourd’hui.</p>
                <div className="row">
                  {canCheck ? (
                    <button type="button" className="btn btn-primary" onClick={checkIn} disabled={busy}>
                      <Icon name="clock" size={16} />
                      {busy ? 'Traitement…' : 'Pointer mon arrivée'}
                    </button>
                  ) : (
                    <span className="small muted">Le pointage n’est pas activé pour votre compte.</span>
                  )}
                  <Link to="/attendance" className="btn btn-ghost btn-sm">
                    Mon pointage →
                  </Link>
                </div>
              </>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Mes soldes de congés</div>
              <div className="card__subtitle">Année en cours</div>
            </div>
            <Link to="/leave" className="btn btn-secondary btn-sm">
              Mes congés →
            </Link>
          </div>
          <div className="card__body stack-sm">
            {data.leaveBalances.length === 0 && (
              <EmptyState icon="calendar" title="Aucun solde initialisé">
                Vos soldes apparaîtront ici dès qu’ils seront ouverts par le service RH.
              </EmptyState>
            )}
            {data.leaveBalances.map((balance) => {
              const total = Number(balance.entitled_days) + Number(balance.carried_over_days);
              const used = Number(balance.used_days);
              const remaining = Number(balance.remaining_days);
              const pct = total > 0 ? Math.min(100, Math.max(0, (remaining / total) * 100)) : 0;
              return (
                <div key={balance.leave_type_code}>
                  <div className="row-between" style={{ marginBottom: 4 }}>
                    <strong style={{ fontSize: '0.88rem' }}>{balance.leave_type}</strong>
                    <span className="small muted">
                      {fmtNumber(remaining)} restant(s) / {fmtNumber(total)} · {fmtNumber(used)} utilisé(s)
                    </span>
                  </div>
                  <div className="progress">
                    <div
                      className={`progress__bar ${pct > 50 ? 'success' : pct > 20 ? 'warning' : 'danger'}`}
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                </div>
              );
            })}
            {data.leaveBalances.length > 0 && (
              <div className="small muted" style={{ marginTop: 6 }}>
                Les jours sont décomptés du lundi au vendredi, hors jours fériés. Le solde est débité à la validation finale RH.
              </div>
            )}
          </div>
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div className="card__title">Mes prochains congés et demandes en cours</div>
          <Link to="/leave" className="btn btn-secondary btn-sm">
            Gérer mes congés
          </Link>
        </div>
        {data.upcomingLeaves.length === 0 ? (
          <EmptyState icon="calendar" title="Aucun congé à venir">
            Soumettez une demande depuis la page « Mes congés ».
          </EmptyState>
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Type</th>
                  <th>Du</th>
                  <th>Au</th>
                  <th className="num">Jours ouvrés</th>
                  <th>Statut</th>
                </tr>
              </thead>
              <tbody>
                {data.upcomingLeaves.map((leave) => (
                  <tr key={leave.id}>
                    <td>{leave.leave_type}</td>
                    <td>{fmtDate(leave.start_date)}</td>
                    <td>{fmtDate(leave.end_date)}</td>
                    <td className="num">{fmtNumber(leave.working_days)}</td>
                    <td>
                      <StatusBadge meta={leaveMeta(leave.status)} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {data.unreadNotifications > 0 && (
        <Alert tone="info">
          Vous avez <strong>{data.unreadNotifications}</strong> notification(s) non lue(s).{' '}
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => navigate('/notifications')}>
            Consulter mes notifications →
          </button>
        </Alert>
      )}
    </section>
  );
}

/* ============================================================
   Section « Mon équipe »
   ============================================================ */

function TeamSection() {
  const navigate = useNavigate();
  const state = useApi<TeamDashboard>(() => api.get<TeamDashboard>('/dashboard/team').then((r) => r.data), []);

  if (state.loading && !state.data) return <LoadingBlock label="Chargement du tableau de bord équipe…" />;
  if (state.error) return <ErrorAlert error={state.error} />;
  const data = state.data;
  if (!data) return null;

  const a = data.todayAttendance;

  return (
    <section className="stack">
      <SectionTitle icon="users" title="Mon équipe" subtitle="Effectif, présences du jour et demandes à traiter" />

      <div className="grid grid-4">
        <StatCard label="Effectif de l’équipe" value={data.headcount} hint="Employés actifs rattachés" color={C.primary} />
        <StatCard label="Congés à valider" value={data.pendingManagerApprovals} hint="En attente de votre avis" color={C.warning} />
        <StatCard label="Présents aujourd’hui" value={a.present + a.open} hint={`${a.open} en poste · ${a.present} journée terminée`} color={C.success} />
        <StatCard label="Absents aujourd’hui" value={a.absent} hint={`${a.onLeave} en congé approuvé`} color={C.danger} />
      </div>

      <div className="row">
        {data.pendingManagerApprovals > 0 && (
          <button type="button" className="btn btn-primary" onClick={() => navigate('/leave/approvals')}>
            Traiter les demandes en attente ({data.pendingManagerApprovals})
          </button>
        )}
        <button type="button" className="btn btn-secondary" onClick={() => navigate('/attendance/team')}>
          Suivi des présences →
        </button>
        <span className="small muted">{data.absencesThisMonth} absence(s) enregistrée(s) ce mois-ci</span>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Situation du jour</div>
            <div className="card__subtitle">{fmtWeekdayDate(todayIso())}</div>
          </div>
        </div>
        <div className="card__body">
          <div className="grid" style={{ gridTemplateColumns: 'repeat(auto-fit, minmax(120px, 1fr))', gap: 12 }}>
            <div className="stat-card" style={accent(C.success)}>
              <div className="stat-card__label">Présents</div>
              <div className="stat-card__value">{a.present}</div>
            </div>
            <div className="stat-card" style={accent(C.info)}>
              <div className="stat-card__label">En poste</div>
              <div className="stat-card__value">{a.open}</div>
            </div>
            <div className="stat-card" style={accent(C.warning)}>
              <div className="stat-card__label">Incomplets</div>
              <div className="stat-card__value">{a.incomplete}</div>
            </div>
            <div className="stat-card" style={accent(C.teal)}>
              <div className="stat-card__label">En congé</div>
              <div className="stat-card__value">{a.onLeave}</div>
            </div>
            <div className="stat-card" style={accent(C.danger)}>
              <div className="stat-card__label">Absents</div>
              <div className="stat-card__value">{a.absent}</div>
            </div>
          </div>
        </div>
      </div>

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div className="card__title">Membres de l’équipe</div>
          </div>
          {data.members.length === 0 ? (
            <EmptyState icon="users" title="Aucun membre dans votre équipe">
              Les employés dont vous êtes le manager apparaîtront ici.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Employé</th>
                    <th>Poste</th>
                    <th>Aujourd’hui</th>
                  </tr>
                </thead>
                <tbody>
                  {data.members.map((member) => (
                    <tr key={member.id}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{member.full_name}</div>
                        <div className="small muted">{member.department}</div>
                      </td>
                      <td>{member.position}</td>
                      <td>
                        {member.on_leave ? (
                          <StatusBadge meta={{ label: 'En congé', tone: 'primary' }} />
                        ) : member.attendance_status ? (
                          <StatusBadge
                            meta={{
                              label:
                                member.attendance_status === 'PRESENT'
                                  ? 'Présent'
                                  : member.attendance_status === 'OPEN'
                                    ? 'En poste'
                                    : 'Incomplet',
                              tone:
                                member.attendance_status === 'PRESENT'
                                  ? 'success'
                                  : member.attendance_status === 'OPEN'
                                    ? 'info'
                                    : 'warning',
                            }}
                          />
                        ) : (
                          <span className="small muted">Non pointé</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Congés à venir ou en cours</div>
          </div>
          {data.upcomingLeaves.length === 0 ? (
            <EmptyState icon="calendar" title="Aucun congé planifié">
              Les demandes de votre équipe apparaîtront ici.
            </EmptyState>
          ) : (
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Employé</th>
                    <th>Type</th>
                    <th>Période</th>
                    <th>Statut</th>
                  </tr>
                </thead>
                <tbody>
                  {data.upcomingLeaves.map((leave) => (
                    <tr key={leave.id}>
                      <td style={{ fontWeight: 600 }}>{leave.employee_name}</td>
                      <td>{leave.leave_type}</td>
                      <td>
                        {fmtDate(leave.start_date)} → {fmtDate(leave.end_date)}
                      </td>
                      <td>
                        <StatusBadge meta={leaveMeta(leave.status)} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </div>
    </section>
  );
}

/* ============================================================
   Section « RH »
   ============================================================ */

function DistributionBars({
  rows,
  color,
}: {
  rows: { label: string; count: number; color?: string }[];
  color?: string;
}) {
  const max = Math.max(1, ...rows.map((r) => r.count));
  if (rows.length === 0) {
    return <div className="small muted">Aucune donnée à afficher.</div>;
  }
  return (
    <div className="stack-sm">
      {rows.map((row) => (
        <div key={row.label}>
          <div className="row-between" style={{ marginBottom: 3 }}>
            <span style={{ fontSize: '0.85rem' }}>{row.label}</span>
            <strong style={{ fontSize: '0.85rem' }}>{row.count}</strong>
          </div>
          <div className="progress">
            <div
              className="progress__bar"
              style={{ width: `${(row.count / max) * 100}%`, background: row.color ?? color ?? 'var(--color-primary-500)' }}
            />
          </div>
        </div>
      ))}
    </div>
  );
}

function HrSection() {
  const navigate = useNavigate();
  const state = useApi<HrDashboard>(() => api.get<HrDashboard>('/dashboard/hr').then((r) => r.data), []);

  if (state.loading && !state.data) return <LoadingBlock label="Chargement du tableau de bord RH…" />;
  if (state.error) return <ErrorAlert error={state.error} />;
  const data = state.data;
  if (!data) return null;

  const a = data.todayAttendance;
  const departmentChart = data.employeesByDepartment.map((row) => ({ name: row.department, effectif: Number(row.count) }));

  return (
    <section className="stack">
      <SectionTitle icon="building" title="Pilotage RH" subtitle="Effectifs, congés, documents et absences" />

      <div className="grid grid-4">
        <StatCard label="Employés actifs" value={data.totalActiveEmployees} hint={`${data.totalArchivedEmployees} archivé(s)`} color={C.primary} />
        <StatCard label="Congés à valider (RH)" value={data.pendingHrApprovals} hint="Validation finale en attente" color={C.warning} />
        <StatCard label="Documents en attente" value={data.pendingDocuments} hint="Demandes à traiter" color={C.info} />
        <StatCard label="Absences injustifiées (mois)" value={data.unjustifiedAbsencesThisMonth} hint="Sur le mois en cours" color={C.danger} />
      </div>

      <div className="row">
        {data.pendingHrApprovals > 0 && (
          <button type="button" className="btn btn-primary" onClick={() => navigate('/leave/approvals')}>
            Valider les congés ({data.pendingHrApprovals})
          </button>
        )}
        {data.pendingDocuments > 0 && (
          <button type="button" className="btn btn-secondary" onClick={() => navigate('/documents/requests')}>
            Traiter les documents ({data.pendingDocuments})
          </button>
        )}
        <button type="button" className="btn btn-ghost" onClick={() => navigate('/employees')}>
          Gérer les employés →
        </button>
      </div>

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Présences du jour</div>
            <div className="card__subtitle">{fmtWeekdayDate(todayIso())}</div>
          </div>
        </div>
        <div className="card__body">
          <div className="grid" style={{ gridTemplateColumns: 'repeat(auto-fit, minmax(130px, 1fr))', gap: 12 }}>
            <div className="stat-card" style={accent(C.success)}>
              <div className="stat-card__label">Présents</div>
              <div className="stat-card__value">{a.present}</div>
            </div>
            <div className="stat-card" style={accent(C.info)}>
              <div className="stat-card__label">En poste</div>
              <div className="stat-card__value">{a.open}</div>
            </div>
            <div className="stat-card" style={accent(C.warning)}>
              <div className="stat-card__label">Incomplets</div>
              <div className="stat-card__value">{a.incomplete}</div>
            </div>
            <div className="stat-card" style={accent(C.teal)}>
              <div className="stat-card__label">En congé</div>
              <div className="stat-card__value">{a.onLeave}</div>
            </div>
            <div className="stat-card" style={accent(C.danger)}>
              <div className="stat-card__label">Absents</div>
              <div className="stat-card__value">{a.absent}</div>
            </div>
          </div>
        </div>
      </div>

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Effectif actif par département</div>
              <div className="card__subtitle">Répartition des employés actifs</div>
            </div>
          </div>
          <div className="card__body">
            {departmentChart.length === 0 ? (
              <EmptyState icon="building" title="Aucun département" />
            ) : (
              <ResponsiveContainer width="100%" height={260}>
                <BarChart data={departmentChart} margin={{ top: 8, right: 16, left: 0, bottom: 8 }}>
                  <CartesianGrid strokeDasharray="3 3" vertical={false} stroke="var(--color-border)" />
                  <XAxis dataKey="name" tick={CHART_AXIS_TICK} interval={0} angle={-15} textAnchor="end" height={56} />
                  <YAxis allowDecimals={false} tick={CHART_AXIS_TICK} />
                  <Tooltip {...CHART_TOOLTIP_STYLE} />
                  <Bar dataKey="effectif" name="Effectif" fill="var(--color-primary-500)" radius={[6, 6, 0, 0]} maxBarSize={56} />
                </BarChart>
              </ResponsiveContainer>
            )}
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Répartition des demandes de congé</div>
          </div>
          <div className="card__body">
            <DistributionBars
              rows={data.leaveRequestsByStatus.map((row) => ({
                label: leaveMeta(row.status).label,
                count: Number(row.count),
                color: LEAVE_COLORS[row.status],
              }))}
            />
            <hr className="divider" />
            <div className="card__title" style={{ marginBottom: 10 }}>
              Documents administratifs
            </div>
            <DistributionBars
              rows={data.documentsByStatus.map((row) => ({
                label: row.status,
                count: Number(row.count),
                color: DOC_COLORS[row.status],
              }))}
            />
          </div>
        </div>
      </div>

      <div className="card">
        <div className="card__header">
          <div className="card__title">Employés en congé aujourd’hui</div>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => navigate('/leave/approvals')}>
            Toutes les demandes →
          </button>
        </div>
        {data.onLeaveToday.length === 0 ? (
          <EmptyState icon="calendarCheck" title="Aucun employé en congé aujourd’hui" />
        ) : (
          <div className="table-wrap">
            <table className="table">
              <thead>
                <tr>
                  <th>Employé</th>
                  <th>Département</th>
                  <th>Type de congé</th>
                  <th>Période</th>
                </tr>
              </thead>
              <tbody>
                {data.onLeaveToday.map((row) => (
                  <tr key={`${row.employee_id}-${row.start_date}`}>
                    <td style={{ fontWeight: 600 }}>{row.employee_name}</td>
                    <td>{row.department}</td>
                    <td>{row.leave_type}</td>
                    <td>
                      {fmtDate(row.start_date)} → {fmtDate(row.end_date)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}

/* ============================================================
   Section « Global » (ADMIN)
   ============================================================ */

function GlobalSection() {
  const state = useApi<GlobalDashboard>(() => api.get<GlobalDashboard>('/dashboard/global').then((r) => r.data), []);

  if (state.loading && !state.data) return <LoadingBlock label="Chargement du tableau de bord global…" />;
  if (state.error) return <ErrorAlert error={state.error} />;
  const data = state.data;
  if (!data) return null;

  const roleChart = data.usersByRole.map((row) => ({ name: roleLabel(row.role), value: Number(row.count) }));
  const attendanceRows = data.attendanceToday.map((row) => ({
    label: row.status === 'PRESENT' ? 'Présents' : row.status === 'OPEN' ? 'En poste' : 'Incomplets',
    count: Number(row.count),
    color: row.status === 'PRESENT' ? C.success : row.status === 'OPEN' ? C.info : C.warning,
  }));

  return (
    <section className="stack">
      <SectionTitle icon="globe" title="Vue globale" subtitle="Activité de la plateforme et indicateurs clés" />

      <div className="grid grid-4">
        <StatCard label="Comptes utilisateurs" value={data.totalUsers} color={C.primary} />
        <StatCard label="Employés actifs" value={data.totalActiveEmployees} color={C.success} />
        <StatCard label="Départements / Postes" value={`${data.totalDepartments} / ${data.totalPositions}`} color={C.info} />
        <StatCard label="Événements d’audit" value={fmtNumber(data.auditEventsTotal, 0)} hint={`${data.absencesThisMonth} absence(s) ce mois-ci`} color={C.neutral} />
      </div>

      <div className="grid grid-2">
        <div className="card">
          <div className="card__header">
            <div>
              <div className="card__title">Utilisateurs par rôle</div>
            </div>
          </div>
          <div className="card__body">
            <ResponsiveContainer width="100%" height={260}>
              <PieChart>
                <Pie data={roleChart} dataKey="value" nameKey="name" innerRadius={55} outerRadius={90} paddingAngle={3} label>
                  {roleChart.map((entry, index) => (
                    <Cell key={entry.name} fill={CHART_COLORS[index % CHART_COLORS.length]} />
                  ))}
                </Pie>
                <Tooltip {...CHART_TOOLTIP_STYLE} />
              </PieChart>
            </ResponsiveContainer>
            <div className="row" style={{ justifyContent: 'center', gap: 14 }}>
              {roleChart.map((entry, index) => (
                <span key={entry.name} className="small row" style={{ gap: 5 }}>
                  <span
                    style={{
                      width: 10,
                      height: 10,
                      borderRadius: 3,
                      display: 'inline-block',
                      background: CHART_COLORS[index % CHART_COLORS.length],
                    }}
                  />
                  {entry.name} ({entry.value})
                </span>
              ))}
            </div>
          </div>
        </div>

        <div className="card">
          <div className="card__header">
            <div className="card__title">Activité</div>
          </div>
          <div className="card__body stack-sm">
            <div className="card__title" style={{ marginBottom: 4 }}>
              Demandes de congé par statut
            </div>
            <DistributionBars
              rows={data.leaveRequestsByStatus.map((row) => ({
                label: leaveMeta(row.status).label,
                count: Number(row.count),
                color: LEAVE_COLORS[row.status],
              }))}
            />
            <hr className="divider" />
            <div className="card__title" style={{ marginBottom: 4 }}>
              Demandes de documents par statut
            </div>
            <DistributionBars
              rows={data.documentsByStatus.map((row) => ({
                label: row.status,
                count: Number(row.count),
                color: DOC_COLORS[row.status],
              }))}
            />
            <hr className="divider" />
            <div className="card__title" style={{ marginBottom: 4 }}>
              Pointages du jour
            </div>
            <DistributionBars rows={attendanceRows} />
          </div>
        </div>
      </div>
    </section>
  );
}

/* ============================================================
   Page
   ============================================================ */

export function DashboardPage() {
  const { user, hasPerm } = useAuth();
  const canSelf = hasPerm('dashboard:self');
  const canTeam = hasPerm('dashboard:team');
  const canHr = hasPerm('dashboard:hr');
  const canGlobal = hasPerm('dashboard:global');
  const hasAny = canSelf || canTeam || canHr || canGlobal;

  return (
    <div className="stack">
      <PageHeader
        title={`Bonjour${user ? `, ${user.email.split('@')[0]}` : ''}`}
        subtitle={`${fmtWeekdayDate(todayIso())} · ${user?.roleName ?? ''}`}
      />
      {!hasAny && (
        <EmptyState icon="dashboard" title="Aucun tableau de bord disponible">
          Votre rôle ne dispose d’aucune permission de tableau de bord.
        </EmptyState>
      )}
      {canSelf && <SelfSection />}
      {canTeam && <TeamSection />}
      {canHr && <HrSection />}
      {canGlobal && <GlobalSection />}
    </div>
  );
}
