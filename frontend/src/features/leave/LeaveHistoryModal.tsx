import { useEffect, useState } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { ErrorAlert, LoadingBlock, Modal, StatusBadge } from '../../shared/components/ui';
import { fmtDate, fmtDateTime, fmtNumber, LEAVE_ACTION_LABELS, LEAVE_STATUS } from '../../shared/lib/format';
import type { LeaveHistoryResponse, LeaveRequestResponse } from '../../types/api';

export function LeaveHistoryModal({
  requestId,
  onClose,
}: {
  requestId: number | null;
  onClose: () => void;
}) {
  const [request, setRequest] = useState<LeaveRequestResponse | null>(null);
  const [history, setHistory] = useState<LeaveHistoryResponse[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);

  useEffect(() => {
    if (requestId == null) {
      setRequest(null);
      setHistory([]);
      setError(null);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    Promise.all([
      api.get<LeaveRequestResponse>(`/leave-requests/${requestId}`).then((r) => r.data),
      api.get<LeaveHistoryResponse[]>(`/leave-requests/${requestId}/history`).then((r) => r.data),
    ])
      .then(([req, hist]) => {
        if (cancelled) return;
        setRequest(req);
        setHistory(hist);
      })
      .catch((err) => {
        if (!cancelled) setError(toApiError(err));
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [requestId]);

  return (
    <Modal
      open={requestId != null}
      title="Historique de la demande"
      onClose={onClose}
      wide
      footer={
        <button type="button" className="btn btn-secondary" onClick={onClose}>
          Fermer
        </button>
      }
    >
      {loading && !request ? (
        <LoadingBlock label="Chargement de l’historique…" />
      ) : error ? (
        <ErrorAlert error={error} />
      ) : request ? (
        <div className="stack">
          <div className="card" style={{ boxShadow: 'none' }}>
            <div className="card__body">
              <dl className="kv">
                <dt>Employé</dt>
                <dd>{request.employeeName}</dd>
                <dt>Type de congé</dt>
                <dd>{request.leaveTypeName}</dd>
                <dt>Période</dt>
                <dd>
                  du {fmtDate(request.startDate)} au {fmtDate(request.endDate)}
                </dd>
                <dt>Jours ouvrés décomptés</dt>
                <dd>{fmtNumber(request.workingDays)} jour(s)</dd>
                <dt>Statut actuel</dt>
                <dd>
                  <StatusBadge meta={LEAVE_STATUS[request.status]} />
                </dd>
                {request.reason && (
                  <>
                    <dt>Motif</dt>
                    <dd>{request.reason}</dd>
                  </>
                )}
                {request.managerComment && (
                  <>
                    <dt>Commentaire manager</dt>
                    <dd>{request.managerComment}</dd>
                  </>
                )}
                {request.hrComment && (
                  <>
                    <dt>Commentaire RH</dt>
                    <dd>{request.hrComment}</dd>
                  </>
                )}
                {request.cancellationReason && (
                  <>
                    <dt>Motif d’annulation</dt>
                    <dd>{request.cancellationReason}</dd>
                  </>
                )}
              </dl>
            </div>
          </div>

          <div className="timeline">
            {history.map((entry) => (
              <div className="timeline__item" key={entry.id}>
                <div className="timeline__dot" />
                <div className="timeline__content">
                  <div className="row-between">
                    <strong style={{ fontSize: '0.9rem' }}>
                      {LEAVE_ACTION_LABELS[entry.action] ?? entry.action}
                    </strong>
                    <span className="small muted">{fmtDateTime(entry.createdAt)}</span>
                  </div>
                  <div className="small muted">
                    {entry.actorEmail ?? 'Système'}
                    {entry.fromStatus && entry.toStatus && (
                      <>
                        {' '}
                        · {LEAVE_STATUS[entry.fromStatus]?.label ?? entry.fromStatus} →{' '}
                        {LEAVE_STATUS[entry.toStatus]?.label ?? entry.toStatus}
                      </>
                    )}
                  </div>
                  {entry.comment && <div className="small" style={{ marginTop: 4 }}>{entry.comment}</div>}
                </div>
              </div>
            ))}
            {history.length === 0 && <div className="small muted">Aucun événement enregistré.</div>}
          </div>
        </div>
      ) : null}
    </Modal>
  );
}
