import { useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { Icon } from '../../shared/components/Icon';
import {
  Alert,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  StatusBadge,
} from '../../shared/components/ui';
import { useApi } from '../../shared/hooks/useApi';
import { DOCUMENT_STATUS, fmtDate, fmtDateTime, fmtFileSize } from '../../shared/lib/format';
import type { DocumentRequestResponse, PageResponse } from '../../types/api';
import { downloadDocument } from './downloadDocument';

const PAGE_SIZE = 10;

function DecisionDialog({
  target,
  mode,
  onClose,
  onDone,
}: {
  target: DocumentRequestResponse | null;
  mode: 'approve' | 'reject';
  onClose: () => void;
  onDone: (message: string) => void;
}) {
  const [comment, setComment] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const approve = mode === 'approve';
  const commentMissing = !approve && comment.trim().length === 0;

  const close = () => {
    if (busy) return;
    setComment('');
    setError(null);
    setTouched(false);
    onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    if (!target) return;
    setTouched(true);
    if (commentMissing) return;
    setBusy(true);
    setError(null);
    try {
      await api.post(`/document-requests/${target.id}/${approve ? 'approve' : 'reject'}`, {
        comment: comment.trim() || null,
      });
      setComment('');
      setTouched(false);
      onDone(
        approve
          ? `Demande approuvée : le document PDF a été généré pour ${target.employeeName} et est téléchargeable.`
          : `Demande refusée pour ${target.employeeName}. L’employé a été notifié.`,
      );
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={target != null}
      title={approve ? 'Approuver la demande de document' : 'Refuser la demande de document'}
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button
            type="submit"
            form="doc-decision-form"
            className={approve ? 'btn btn-success' : 'btn btn-danger'}
            disabled={busy}
          >
            {busy ? 'Traitement…' : approve ? 'Approuver et générer le PDF' : 'Confirmer le refus'}
          </button>
        </>
      }
    >
      {target && (
        <form id="doc-decision-form" onSubmit={submit} noValidate className="stack-sm">
          <ErrorAlert error={error} />
          <div className="card" style={{ boxShadow: 'none' }}>
            <div className="card__body">
              <dl className="kv">
                <dt>Employé</dt>
                <dd>{target.employeeName}</dd>
                <dt>Type de document</dt>
                <dd>{target.documentTypeName}</dd>
                {target.purpose && (
                  <>
                    <dt>Objet</dt>
                    <dd>{target.purpose}</dd>
                  </>
                )}
                {target.addressedTo && (
                  <>
                    <dt>Destinataire</dt>
                    <dd>{target.addressedTo}</dd>
                  </>
                )}
                {target.attendanceFrom && target.attendanceTo && (
                  <>
                    <dt>Période</dt>
                    <dd>
                      du {fmtDate(target.attendanceFrom)} au {fmtDate(target.attendanceTo)}
                    </dd>
                  </>
                )}
                <dt>Demandée le</dt>
                <dd>{fmtDateTime(target.createdAt)}</dd>
              </dl>
            </div>
          </div>
          {approve && (
            <Alert tone="info">
              L’approbation génère automatiquement le document PDF, l’enregistre et notifie l’employé. Une référence unique
              lui est attribuée.
            </Alert>
          )}
          <div className="field">
            <label htmlFor="doc-decision-comment">
              Commentaire {approve ? '(facultatif)' : '*'}
            </label>
            <textarea
              id="doc-decision-comment"
              value={comment}
              maxLength={500}
              placeholder={approve ? 'Commentaire interne ou à l’attention de l’employé…' : 'Indiquez le motif du refus…'}
              onChange={(event) => setComment(event.target.value)}
            />
            {touched && commentMissing && <span className="field__error">Le motif du refus est obligatoire.</span>}
          </div>
        </form>
      )}
    </Modal>
  );
}

export function DocumentRequestsPage() {
  const [status, setStatus] = useState('PENDING');
  const [page, setPage] = useState(0);
  const [success, setSuccess] = useState<string | null>(null);
  const [downloadError, setDownloadError] = useState<ApiErrorInfo | null>(null);
  const [downloadingId, setDownloadingId] = useState<number | null>(null);
  const [decision, setDecision] = useState<{ target: DocumentRequestResponse; mode: 'approve' | 'reject' } | null>(
    null,
  );

  const state = useApi<PageResponse<DocumentRequestResponse>>(
    () =>
      api
        .get<PageResponse<DocumentRequestResponse>>('/document-requests', {
          params: { page, size: PAGE_SIZE, status: status || undefined },
        })
        .then((r) => r.data),
    [page, status],
  );

  const handleDownload = async (request: DocumentRequestResponse) => {
    if (!request.document) return;
    setDownloadError(null);
    setDownloadingId(request.document.id);
    try {
      await downloadDocument(request.document.id, request.document.fileName);
    } catch (err) {
      setDownloadError(toApiError(err));
    } finally {
      setDownloadingId(null);
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title="Demandes de documents"
        subtitle="Traitez les demandes administratives : approuvez pour générer le PDF ou refusez avec motif."
      />

      {success && <Alert tone="success">{success}</Alert>}
      {downloadError && <ErrorAlert error={downloadError} />}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Toutes les demandes</div>
            <div className="card__subtitle">Les demandes en attente sont affichées par défaut.</div>
          </div>
          <div className="row">
            <label htmlFor="doc-status" className="small muted">
              Statut
            </label>
            <select
              id="doc-status"
              value={status}
              style={{ width: 190 }}
              onChange={(event) => {
                setStatus(event.target.value);
                setPage(0);
              }}
            >
              <option value="PENDING">En attente</option>
              <option value="APPROVED">Approuvées</option>
              <option value="REJECTED">Refusées</option>
              <option value="CANCELLED">Annulées</option>
              <option value="">Tous les statuts</option>
            </select>
          </div>
        </div>

        {state.loading && !state.data ? (
          <LoadingBlock label="Chargement des demandes…" />
        ) : state.error ? (
          <div className="card__body">
            <ErrorAlert error={state.error} />
          </div>
        ) : !state.data || state.data.content.length === 0 ? (
          <EmptyState icon="folderOpen" title="Aucune demande">
            {status === 'PENDING'
              ? 'Toutes les demandes de documents ont été traitées.'
              : 'Aucune demande ne correspond à ce filtre.'}
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Employé</th>
                    <th>Document</th>
                    <th>Justificatifs fournis</th>
                    <th>Demandée le</th>
                    <th>Statut / décision</th>
                    <th>Référence</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {state.data.content.map((request) => (
                    <tr key={request.id}>
                      <td style={{ fontWeight: 600 }}>{request.employeeName}</td>
                      <td>{request.documentTypeName}</td>
                      <td style={{ maxWidth: 240 }}>
                        {request.purpose && <div className="small">{request.purpose}</div>}
                        {request.addressedTo && <div className="small muted">À : {request.addressedTo}</div>}
                        {request.attendanceFrom && request.attendanceTo && (
                          <div className="small muted">
                            Période : {fmtDate(request.attendanceFrom)} → {fmtDate(request.attendanceTo)}
                          </div>
                        )}
                        {!request.purpose && !request.addressedTo && !request.attendanceFrom && (
                          <span className="muted">—</span>
                        )}
                      </td>
                      <td>{fmtDateTime(request.createdAt)}</td>
                      <td>
                        <StatusBadge meta={DOCUMENT_STATUS[request.status]} />
                        {request.decisionComment && (
                          <div className="small muted" style={{ marginTop: 4 }}>
                            {request.decisionComment}
                          </div>
                        )}
                      </td>
                      <td>
                        {request.document ? (
                          <div className="small">
                            <div className="mono">{request.document.referenceNumber}</div>
                            <div className="muted">{fmtFileSize(request.document.fileSize)}</div>
                          </div>
                        ) : (
                          <span className="muted">—</span>
                        )}
                      </td>
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          {request.status === 'PENDING' && (
                            <>
                              <button
                                type="button"
                                className="btn btn-success btn-sm"
                                onClick={() => setDecision({ target: request, mode: 'approve' })}
                              >
                                Approuver
                              </button>
                              <button
                                type="button"
                                className="btn btn-danger btn-sm"
                                onClick={() => setDecision({ target: request, mode: 'reject' })}
                              >
                                Refuser
                              </button>
                            </>
                          )}
                          {request.document && (
                            <button
                              type="button"
                              className="btn btn-secondary btn-sm"
                              disabled={downloadingId === request.document.id}
                              onClick={() => handleDownload(request)}
                            >
                              {downloadingId !== request.document.id && <Icon name="download" size={14} />}
                              {downloadingId === request.document.id ? 'Téléchargement…' : 'PDF'}
                            </button>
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
                page={state.data.page}
                size={state.data.size}
                totalElements={state.data.totalElements}
                totalPages={state.data.totalPages}
                onChange={setPage}
              />
            </div>
          </>
        )}
      </div>

      <DecisionDialog
        target={decision?.target ?? null}
        mode={decision?.mode ?? 'approve'}
        onClose={() => setDecision(null)}
        onDone={(message) => {
          setDecision(null);
          setSuccess(message);
          state.reload();
        }}
      />
    </div>
  );
}
