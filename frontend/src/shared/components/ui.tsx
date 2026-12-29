import { useEffect, useState, type ReactNode } from 'react';
import type { ApiErrorInfo } from '../api/apiError';
import type { StatusMeta } from '../lib/format';
import { Icon, type IconName } from './Icon';

/* --------------------------------- Chargement ------------------------------- */

export function Spinner() {
  return <div className="spinner" aria-hidden="true" />;
}

export function LoadingBlock({ label = 'Chargement…' }: { label?: string }) {
  return (
    <div className="spinner-wrap" role="status">
      <div className="spinner" aria-hidden="true" />
      <span>{label}</span>
    </div>
  );
}

/* ---------------------------------- Alertes -------------------------------- */

export function Alert({
  tone = 'info',
  children,
}: {
  tone?: 'info' | 'success' | 'warning' | 'error';
  children: ReactNode;
}) {
  const icon: IconName =
    tone === 'error' ? 'alertCircle' : tone === 'success' ? 'checkCircle' : tone === 'warning' ? 'alertTriangle' : 'info';
  return (
    <div className={`alert alert-${tone}`} role={tone === 'error' ? 'alert' : 'status'}>
      <Icon name={icon} size={18} className="alert__icon" />
      <div className="grow">{children}</div>
    </div>
  );
}

export function ErrorAlert({ error }: { error: ApiErrorInfo | string | null | undefined }) {
  if (!error) return null;
  const message = typeof error === 'string' ? error : error.message;
  return <Alert tone="error">{message}</Alert>;
}

export function EmptyState({ icon = 'inbox', title, children }: { icon?: IconName; title: string; children?: ReactNode }) {
  return (
    <div className="empty-state">
      <div className="empty-state__icon" aria-hidden="true">
        <Icon name={icon} size={28} strokeWidth={1.5} />
      </div>
      <strong>{title}</strong>
      {children}
    </div>
  );
}

/* ---------------------------------- Badges --------------------------------- */

export type BadgeTone = 'neutral' | 'success' | 'warning' | 'danger' | 'info' | 'primary';

export function Badge({ tone = 'neutral', children }: { tone?: BadgeTone; children: ReactNode }) {
  const cls = tone === 'neutral' ? 'badge' : `badge badge-${tone}`;
  return <span className={cls}>{children}</span>;
}

export function StatusBadge({ meta, fallback }: { meta: StatusMeta | undefined; fallback?: string }) {
  if (!meta) return <Badge>{fallback ?? '—'}</Badge>;
  return <Badge tone={meta.tone}>{meta.label}</Badge>;
}

/* -------------------------------- En-tête page ------------------------------ */

export function PageHeader({
  title,
  subtitle,
  actions,
}: {
  title: string;
  subtitle?: ReactNode;
  actions?: ReactNode;
}) {
  return (
    <div className="page-header">
      <div>
        <h1>{title}</h1>
        {subtitle && <p className="page-header__subtitle">{subtitle}</p>}
      </div>
      {actions && <div className="page-header__actions">{actions}</div>}
    </div>
  );
}

/* --------------------------------- Pagination ------------------------------- */

export function Pagination({
  page,
  size,
  totalElements,
  totalPages,
  onChange,
}: {
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  onChange: (page: number) => void;
}) {
  if (totalElements === 0) return null;
  const from = page * size + 1;
  const to = Math.min(totalElements, (page + 1) * size);
  return (
    <div className="pagination">
      <span>
        {from}–{to} sur {totalElements}
      </span>
      <div className="row">
        <button type="button" className="btn btn-secondary btn-sm" disabled={page <= 0} onClick={() => onChange(page - 1)}>
          ← Précédent
        </button>
        <span>
          Page {page + 1} / {Math.max(totalPages, 1)}
        </span>
        <button
          type="button"
          className="btn btn-secondary btn-sm"
          disabled={page + 1 >= totalPages}
          onClick={() => onChange(page + 1)}
        >
          Suivant →
        </button>
      </div>
    </div>
  );
}

/* ----------------------------------- Modal ---------------------------------- */

export function Modal({
  open,
  title,
  onClose,
  children,
  footer,
  wide = false,
}: {
  open: boolean;
  title: string;
  onClose: () => void;
  children: ReactNode;
  footer?: ReactNode;
  wide?: boolean;
}) {
  useEffect(() => {
    if (!open) return;
    const handleKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKey);
    const previousOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    return () => {
      document.removeEventListener('keydown', handleKey);
      document.body.style.overflow = previousOverflow;
    };
  }, [open, onClose]);

  if (!open) return null;
  return (
    <div
      className="modal-backdrop"
      role="presentation"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div className={`modal${wide ? ' modal--wide' : ''}`} role="dialog" aria-modal="true" aria-label={title}>
        <div className="modal__header">
          <h2>{title}</h2>
          <button type="button" className="icon-btn" onClick={onClose} aria-label="Fermer">
            <Icon name="x" size={18} />
          </button>
        </div>
        <div className="modal__body">{children}</div>
        {footer && <div className="modal__footer">{footer}</div>}
      </div>
    </div>
  );
}

/* ------------------------------ Dialogue de confirmation ------------------- */

export function ConfirmDialog({
  open,
  title,
  message,
  confirmLabel = 'Confirmer',
  cancelLabel = 'Annuler',
  tone = 'primary',
  busy = false,
  error,
  withReason = false,
  reasonLabel = 'Motif',
  reasonRequired = false,
  reasonPlaceholder,
  onClose,
  onConfirm,
}: {
  open: boolean;
  title: string;
  message?: ReactNode;
  confirmLabel?: string;
  cancelLabel?: string;
  tone?: 'primary' | 'danger' | 'success';
  busy?: boolean;
  error?: ApiErrorInfo | string | null;
  withReason?: boolean;
  reasonLabel?: string;
  reasonRequired?: boolean;
  reasonPlaceholder?: string;
  onClose: () => void;
  onConfirm: (reason: string) => void;
}) {
  const [reason, setReason] = useState('');
  const [touched, setTouched] = useState(false);

  useEffect(() => {
    if (open) {
      setReason('');
      setTouched(false);
    }
  }, [open]);

  const missingReason = withReason && reasonRequired && reason.trim().length === 0;
  const confirmClass = tone === 'danger' ? 'btn btn-danger' : tone === 'success' ? 'btn btn-success' : 'btn btn-primary';

  return (
    <Modal
      open={open}
      title={title}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose} disabled={busy}>
            {cancelLabel}
          </button>
          <button
            type="button"
            className={confirmClass}
            disabled={busy || (touched && missingReason)}
            onClick={() => {
              setTouched(true);
              if (missingReason) return;
              onConfirm(reason.trim());
            }}
          >
            {busy ? 'Traitement…' : confirmLabel}
          </button>
        </>
      }
    >
      <div className="stack-sm">
        {message && <div>{message}</div>}
        <ErrorAlert error={error} />
        {withReason && (
          <div className="field">
            <label htmlFor="confirm-reason">
              {reasonLabel}
              {reasonRequired ? ' *' : ' (facultatif)'}
            </label>
            <textarea
              id="confirm-reason"
              value={reason}
              maxLength={500}
              placeholder={reasonPlaceholder}
              onChange={(event) => setReason(event.target.value)}
            />
            {touched && missingReason && <span className="field__error">Le motif est obligatoire.</span>}
          </div>
        )}
      </div>
    </Modal>
  );
}

/* --------------------------- Mot de passe temporaire ----------------------- */

export function TempPasswordDialog({
  open,
  title,
  password,
  message,
  onClose,
}: {
  open: boolean;
  title: string;
  password: string;
  message?: string;
  onClose: () => void;
}) {
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (open) setCopied(false);
  }, [open]);

  const copy = async () => {
    try {
      await navigator.clipboard.writeText(password);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  };

  return (
    <Modal
      open={open}
      title={title}
      onClose={onClose}
      footer={
        <button type="button" className="btn btn-primary" onClick={onClose}>
          Fermer
        </button>
      }
    >
      <div className="stack-sm">
        {message && <p>{message}</p>}
        <Alert tone="warning">
          Ce mot de passe temporaire n’est affiché qu’une seule fois. Communiquez-le à l’utilisateur par un canal sûr :
          il devra le changer dès sa première connexion.
        </Alert>
        <div className="code-block" data-testid="temp-password">
          {password}
        </div>
        <div>
          <button type="button" className="btn btn-secondary btn-sm" onClick={copy}>
            <Icon name={copied ? 'check' : 'copy'} size={15} />
            {copied ? 'Copié' : 'Copier le mot de passe'}
          </button>
        </div>
      </div>
    </Modal>
  );
}

/* ---------------------------------- Onglets --------------------------------- */

export interface TabItem<T extends string> {
  id: T;
  label: string;
  count?: number;
}

export function Tabs<T extends string>({
  items,
  active,
  onChange,
}: {
  items: TabItem<T>[];
  active: T;
  onChange: (id: T) => void;
}) {
  return (
    <div className="tabs" role="tablist">
      {items.map((item) => (
        <button
          key={item.id}
          type="button"
          role="tab"
          aria-selected={active === item.id}
          className={`tab${active === item.id ? ' active' : ''}`}
          onClick={() => onChange(item.id)}
        >
          {item.label}
          {item.count !== undefined && <span className="tab__count">{item.count}</span>}
        </button>
      ))}
    </div>
  );
}
