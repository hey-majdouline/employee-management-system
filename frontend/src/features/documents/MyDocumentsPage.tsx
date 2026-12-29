import { useMemo, useState, type FormEvent } from 'react';
import { api } from '../../shared/api/client';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon } from '../../shared/components/Icon';
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorAlert,
  LoadingBlock,
  Modal,
  PageHeader,
  Pagination,
  StatusBadge,
} from '../../shared/components/ui';
import { useAction, useApi } from '../../shared/hooks/useApi';
import { DOCUMENT_STATUS, fmtDate, fmtDateTime, fmtFileSize } from '../../shared/lib/format';
import type {
  DocumentRequestResponse,
  DocumentTypeResponse,
  PageResponse,
} from '../../types/api';
import { downloadDocument } from './downloadDocument';

const PAGE_SIZE = 10;

function NewDocumentModal({
  open,
  types,
  onClose,
  onCreated,
}: {
  open: boolean;
  types: DocumentTypeResponse[];
  onClose: () => void;
  onCreated: () => void;
}) {
  const [documentTypeId, setDocumentTypeId] = useState('');
  const [purpose, setPurpose] = useState('');
  const [addressedTo, setAddressedTo] = useState('');
  const [attendanceFrom, setAttendanceFrom] = useState('');
  const [attendanceTo, setAttendanceTo] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [touched, setTouched] = useState(false);

  const selected = types.find((t) => String(t.id) === documentTypeId);
  const needsPeriod = selected?.code === 'ATTENDANCE_CERTIFICATE';
  const periodMissing = needsPeriod && Boolean(!attendanceFrom || !attendanceTo);
  const periodInvalid = needsPeriod && Boolean(attendanceFrom && attendanceTo && attendanceTo < attendanceFrom);

  const reset = () => {
    setDocumentTypeId('');
    setPurpose('');
    setAddressedTo('');
    setAttendanceFrom('');
    setAttendanceTo('');
    setError(null);
    setTouched(false);
  };

  const close = () => {
    reset();
    onClose();
  };

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setTouched(true);
    if (!documentTypeId || periodMissing || periodInvalid) return;
    setBusy(true);
    setError(null);
    try {
      await api.post('/document-requests', {
        documentTypeId: Number(documentTypeId),
        purpose: purpose.trim() || null,
        addressedTo: addressedTo.trim() || null,
        attendanceFrom: needsPeriod ? attendanceFrom : null,
        attendanceTo: needsPeriod ? attendanceTo : null,
      });
      reset();
      onCreated();
    } catch (err) {
      setError(toApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      title="Nouvelle demande de document"
      onClose={close}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={close} disabled={busy}>
            Annuler
          </button>
          <button
            type="submit"
            form="new-document-form"
            className="btn btn-primary"
            disabled={busy || !documentTypeId || periodMissing || periodInvalid}
          >
            {busy ? 'Envoi…' : 'Soumettre la demande'}
          </button>
        </>
      }
    >
      <form id="new-document-form" onSubmit={submit} noValidate className="stack-sm">
        <ErrorAlert error={error} />
        <div className="field">
          <label htmlFor="doc-type">Type de document *</label>
          <select
            id="doc-type"
            value={documentTypeId}
            onChange={(event) => setDocumentTypeId(event.target.value)}
            required
          >
            <option value="">— Choisir un type —</option>
            {types.map((type) => (
              <option key={type.id} value={type.id}>
                {type.name}
              </option>
            ))}
          </select>
          {selected?.description && <span className="field__hint">{selected.description}</span>}
          {selected?.requiresArchivedEmployee && (
            <span className="field__hint">
              <span className="inline-icon">
                <Icon name="alertTriangle" size={14} />
              </span>
              Ce document n’est délivré qu’aux employés archivés (fin de contrat). Votre demande sera refusée si vous êtes
              toujours actif.
            </span>
          )}
        </div>
        <div className="field">
          <label htmlFor="doc-purpose">Objet de la demande (facultatif)</label>
          <input
            id="doc-purpose"
            value={purpose}
            maxLength={500}
            placeholder="Ex. : dossier bancaire, demande de visa, location d’appartement…"
            onChange={(event) => setPurpose(event.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="doc-addressed">Destinataire (facultatif)</label>
          <input
            id="doc-addressed"
            value={addressedTo}
            maxLength={255}
            placeholder="Ex. : À l’attention de M. le directeur de la banque XYZ"
            onChange={(event) => setAddressedTo(event.target.value)}
          />
        </div>
        {needsPeriod && (
          <>
            <Alert tone="info">
              Pour une attestation de présence, précisez la période concernée (elle ne peut pas se terminer dans le futur).
            </Alert>
            <div className="form-grid">
              <div className="field">
                <label htmlFor="doc-from">Période — du *</label>
                <input
                  id="doc-from"
                  type="date"
                  value={attendanceFrom}
                  onChange={(event) => setAttendanceFrom(event.target.value)}
                  required
                />
              </div>
              <div className="field">
                <label htmlFor="doc-to">Période — au *</label>
                <input
                  id="doc-to"
                  type="date"
                  value={attendanceTo}
                  min={attendanceFrom || undefined}
                  onChange={(event) => setAttendanceTo(event.target.value)}
                  required
                />
              </div>
            </div>
            {periodInvalid && <span className="field__error">La date de fin doit être ≥ à la date de début.</span>}
            {touched && periodMissing && !periodInvalid && (
              <span className="field__error">La période est obligatoire pour ce type de document.</span>
            )}
          </>
        )}
        <p className="small muted" style={{ margin: 0 }}>
          Votre demande sera traitée par le service RH. Une fois approuvée, le document PDF sera généré et téléchargeable
          depuis cette page.
        </p>
      </form>
    </Modal>
  );
}

export function MyDocumentsPage() {
  const { hasPerm } = useAuth();
  const [page, setPage] = useState(0);
  const [newOpen, setNewOpen] = useState(false);
  const [success, setSuccess] = useState<string | null>(null);
  const [downloadError, setDownloadError] = useState<ApiErrorInfo | null>(null);
  const [downloadingId, setDownloadingId] = useState<number | null>(null);
  const [cancelTarget, setCancelTarget] = useState<DocumentRequestResponse | null>(null);

  const typesState = useApi<DocumentTypeResponse[]>(
    () => api.get<DocumentTypeResponse[]>('/document-types').then((r) => r.data),
    [],
  );
  const requestsState = useApi<PageResponse<DocumentRequestResponse>>(
    () => api.get<PageResponse<DocumentRequestResponse>>('/document-requests/me', { params: { page, size: PAGE_SIZE } }).then((r) => r.data),
    [page],
  );
  const cancelAction = useAction();

  const types = useMemo(() => typesState.data ?? [], [typesState.data]);
  const requests = requestsState.data;
  const canRequest = hasPerm('document:request');
  const canCancel = hasPerm('document:read:self');
  const canDownload = hasPerm('document:download:self');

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

  const confirmCancel = async () => {
    if (!cancelTarget) return;
    const result = await cancelAction.run(() =>
      api.post<DocumentRequestResponse>(`/document-requests/${cancelTarget.id}/cancel`).then((r) => r.data),
    );
    if (result) {
      setCancelTarget(null);
      setSuccess('Votre demande de document a été annulée.');
      requestsState.reload();
    }
  };

  return (
    <div className="stack">
      <PageHeader
        title="Mes documents"
        subtitle="Demandez vos attestations administratives, suivez leur traitement et téléchargez les PDF approuvés."
        actions={
          canRequest ? (
            <button type="button" className="btn btn-primary" onClick={() => setNewOpen(true)}>
              ＋ Nouvelle demande
            </button>
          ) : undefined
        }
      />

      {success && <Alert tone="success">{success}</Alert>}
      {downloadError && <ErrorAlert error={downloadError} />}

      <div className="card">
        <div className="card__header">
          <div>
            <div className="card__title">Mes demandes de documents</div>
            <div className="card__subtitle">Suivi du traitement par le service RH</div>
          </div>
        </div>
        {requestsState.loading && !requests ? (
          <LoadingBlock label="Chargement de vos demandes…" />
        ) : requestsState.error ? (
          <div className="card__body">
            <ErrorAlert error={requestsState.error} />
          </div>
        ) : !requests || requests.content.length === 0 ? (
          <EmptyState icon="fileText" title="Aucune demande de document">
            {canRequest
              ? 'Cliquez sur « Nouvelle demande » pour demander une attestation de travail, de salaire ou de présence.'
              : 'Aucune demande à afficher.'}
          </EmptyState>
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th>Type de document</th>
                    <th>Objet / destinataire</th>
                    <th>Demandée le</th>
                    <th>Statut</th>
                    <th>Document</th>
                    <th className="actions">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {requests.content.map((request) => (
                    <tr key={request.id}>
                      <td>
                        <div style={{ fontWeight: 600 }}>{request.documentTypeName}</div>
                        {request.attendanceFrom && request.attendanceTo && (
                          <div className="small muted">
                            Période : {fmtDate(request.attendanceFrom)} → {fmtDate(request.attendanceTo)}
                          </div>
                        )}
                      </td>
                      <td style={{ maxWidth: 260 }}>
                        {request.purpose && <div className="small">{request.purpose}</div>}
                        {request.addressedTo && <div className="small muted">À : {request.addressedTo}</div>}
                        {!request.purpose && !request.addressedTo && <span className="muted">—</span>}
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
                            <div className="muted">
                              {fmtFileSize(request.document.fileSize)} · {fmtDate(request.document.generatedAt)}
                            </div>
                          </div>
                        ) : (
                          <span className="muted">—</span>
                        )}
                      </td>
                      <td className="actions">
                        <div className="row" style={{ justifyContent: 'flex-end', gap: 6 }}>
                          {request.document && canDownload && (
                            <button
                              type="button"
                              className="btn btn-primary btn-sm"
                              disabled={downloadingId === request.document.id}
                              onClick={() => handleDownload(request)}
                            >
                              {downloadingId !== request.document.id && <Icon name="download" size={14} />}
                              {downloadingId === request.document.id ? 'Téléchargement…' : 'Télécharger'}
                            </button>
                          )}
                          {request.status === 'PENDING' && canCancel && (
                            <button
                              type="button"
                              className="btn btn-danger btn-sm"
                              onClick={() => {
                                cancelAction.setError(null);
                                setCancelTarget(request);
                              }}
                            >
                              Annuler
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
                page={requests.page}
                size={requests.size}
                totalElements={requests.totalElements}
                totalPages={requests.totalPages}
                onChange={setPage}
              />
            </div>
          </>
        )}
      </div>

      <NewDocumentModal
        open={newOpen}
        types={types}
        onClose={() => setNewOpen(false)}
        onCreated={() => {
          setNewOpen(false);
          setSuccess('Votre demande de document a été soumise au service RH.');
          setPage(0);
          requestsState.reload();
        }}
      />

      <ConfirmDialog
        open={cancelTarget != null}
        title="Annuler la demande de document"
        message={
          cancelTarget ? (
            <>
              Souhaitez-vous vraiment annuler votre demande de <strong>{cancelTarget.documentTypeName}</strong> ?
            </>
          ) : null
        }
        confirmLabel="Annuler la demande"
        cancelLabel="Retour"
        tone="danger"
        busy={cancelAction.busy}
        error={cancelAction.error}
        onClose={() => {
          if (!cancelAction.busy) setCancelTarget(null);
        }}
        onConfirm={confirmCancel}
      />
    </div>
  );
}
