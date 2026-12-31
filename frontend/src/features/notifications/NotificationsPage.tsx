import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api } from '../../shared/api/client';
import { useAuth } from '../../shared/auth/AuthContext';
import {
  Alert,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  PageHeader,
  Pagination,
} from '../../shared/components/ui';
import { Icon, type IconName } from '../../shared/components/Icon';
import { useApi } from '../../shared/hooks/useApi';
import { useLayout } from '../../layout/AppLayout';
import { fmtDateTime } from '../../shared/lib/format';
import type { NotificationResponse, PageResponse } from '../../types/api';

const PAGE_SIZE = 15;

const NOTIFICATION_ICONS: Record<string, IconName> = {
  LEAVE_SUBMITTED: 'calendar',
  LEAVE_MANAGER_APPROVED: 'checkCircle',
  LEAVE_REJECTED_BY_MANAGER: 'xCircle',
  LEAVE_APPROVED: 'checkCircle',
  LEAVE_REJECTED_BY_HR: 'xCircle',
  LEAVE_CANCELLED: 'rotateCcw',
  DOCUMENT_REQUESTED: 'fileText',
  DOCUMENT_APPROVED: 'fileText',
  DOCUMENT_REJECTED: 'xCircle',
  ABSENCE_RECORDED: 'calendarX',
  ABSENCE_UPDATED: 'calendarX',
  ABSENCE_JUSTIFICATION_SUBMITTED: 'clipboardCheck',
  ABSENCE_JUSTIFICATION_APPROVED: 'checkCircle',
  ABSENCE_JUSTIFICATION_REJECTED: 'xCircle',
};

function iconFor(type: string): IconName {
  return NOTIFICATION_ICONS[type] ?? 'bell';
}

export function NotificationsPage() {
  const navigate = useNavigate();
  const { refreshUnread } = useLayout();
  const { hasPerm, hasAnyPerm } = useAuth();
  const [page, setPage] = useState(0);
  const [success, setSuccess] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const [markingAll, setMarkingAll] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  const state = useApi<PageResponse<NotificationResponse>>(
    () => api.get<PageResponse<NotificationResponse>>('/notifications', { params: { page, size: PAGE_SIZE } }).then((r) => r.data),
    [page],
  );

  const data = state.data;
  const unreadOnPage = data ? data.content.filter((n) => !n.readAt).length : 0;

  const markRead = async (notification: NotificationResponse) => {
    if (notification.readAt) return;
    setBusyId(notification.id);
    setActionError(null);
    try {
      await api.patch(`/notifications/${notification.id}/read`);
      state.reload();
      refreshUnread();
    } catch (err) {
      setActionError((err as Error).message || 'Impossible de marquer la notification comme lue.');
    } finally {
      setBusyId(null);
    }
  };

  const markAllRead = async () => {
    setMarkingAll(true);
    setActionError(null);
    try {
      const response = await api.post<{ updated: number }>('/notifications/read-all');
      setSuccess(
        response.data.updated > 0
          ? `${response.data.updated} notification(s) marquée(s) comme lue(s).`
          : 'Toutes vos notifications étaient déjà lues.',
      );
      state.reload();
      refreshUnread();
    } catch (err) {
      setActionError((err as Error).message || 'Impossible de tout marquer comme lu.');
    } finally {
      setMarkingAll(false);
    }
  };

  const targetFor = (notification: NotificationResponse): string | null => {
    if (!notification.resourceType) return null;
    if (notification.resourceType === 'LEAVE_REQUEST') {
      if (hasAnyPerm(['leave:review:manager', 'leave:review:hr'])) return '/leave/approvals';
      if (hasPerm('leave:read:self')) return '/leave';
    }
    if (notification.resourceType === 'DOCUMENT_REQUEST') {
      if (hasAnyPerm(['document:read:all', 'document:process'])) return '/documents/requests';
      if (hasPerm('document:read:self')) return '/documents';
    }
    if (notification.resourceType === 'ABSENCE') {
      if (hasAnyPerm(['attendance:read:team', 'attendance:read:all'])) return '/attendance/team';
      if (hasPerm('attendance:read:self')) return '/attendance';
    }
    return null;
  };

  return (
    <div className="stack">
      <PageHeader
        title="Notifications"
        subtitle="Retrouvez les événements liés à vos congés, documents et absences."
        actions={
          <button
            type="button"
            className="btn btn-secondary"
            onClick={markAllRead}
            disabled={markingAll || !data || data.content.every((n) => n.readAt)}
          >
            {!markingAll && <Icon name="check" size={16} />}
            {markingAll ? 'Traitement…' : 'Tout marquer comme lu'}
          </button>
        }
      />

      {success && <Alert tone="success">{success}</Alert>}
      {actionError && <Alert tone="error">{actionError}</Alert>}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Boîte de notifications</div>
            <div className="card__subtitle">
              {data ? `${data.totalElements} notification(s)` : 'Chargement…'}
              {unreadOnPage > 0 ? ` · ${unreadOnPage} non lue(s) sur cette page` : ''}
            </div>
          </div>
        </div>

        {state.loading && !data ? (
          <LoadingBlock label="Chargement de vos notifications…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !data || data.content.length === 0 ? (
          <EmptyState icon="bell" title="Aucune notification">
            Vous serez notifié ici des décisions prises sur vos demandes et des actions à traiter.
          </EmptyState>
        ) : (
          <>
            <div className="card__body stack-sm" style={{ gap: 8 }}>
              {data.content.map((notification) => {
                const unread = !notification.readAt;
                const target = targetFor(notification);
                return (
                  <div
                    key={notification.id}
                    className="card"
                    style={{
                      boxShadow: 'none',
                      borderLeft: unread ? '4px solid var(--color-primary-500)' : '4px solid transparent',
                      background: unread ? 'var(--color-unread-bg)' : 'var(--color-surface)',
                    }}
                  >
                    <div className="card__body" style={{ padding: 14 }}>
                      <div className="row" style={{ alignItems: 'flex-start', gap: 12 }}>
                        <span className="notification-item__icon" aria-hidden="true">
                          <Icon name={iconFor(notification.type)} size={18} />
                        </span>
                        <div className="grow">
                          <div className="row-between" style={{ gap: 10, alignItems: 'flex-start' }}>
                            <div>
                              <div style={{ fontWeight: unread ? 700 : 600 }}>
                                {notification.title}{' '}
                                {unread && <span className="badge badge-primary">Nouveau</span>}
                              </div>
                              <div className="small" style={{ marginTop: 3 }}>
                                {notification.message}
                              </div>
                            </div>
                            <span className="small muted" style={{ whiteSpace: 'nowrap' }}>
                              {fmtDateTime(notification.createdAt)}
                            </span>
                          </div>
                          <div className="row" style={{ marginTop: 10, gap: 8 }}>
                            {target && (
                              <button
                                type="button"
                                className="btn btn-secondary btn-sm"
                                onClick={() => navigate(target)}
                              >
                                Ouvrir →
                              </button>
                            )}
                            {unread && (
                              <button
                                type="button"
                                className="btn btn-ghost btn-sm"
                                disabled={busyId === notification.id}
                                onClick={() => markRead(notification)}
                              >
                                {busyId === notification.id ? '…' : 'Marquer comme lue'}
                              </button>
                            )}
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>
                );
              })}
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
