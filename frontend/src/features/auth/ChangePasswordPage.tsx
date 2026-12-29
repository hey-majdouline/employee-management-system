import { useState, type FormEvent } from 'react';
import { Navigate, useNavigate } from 'react-router-dom';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon } from '../../shared/components/Icon';
import { ThemeToggle } from '../../shared/components/ThemeToggle';

function passwordIssues(password: string): string[] {
  const issues: string[] = [];
  if (password.length < 12) issues.push('au moins 12 caractères');
  const categories = [/[a-z]/, /[A-Z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((regex) => regex.test(password)).length;
  if (categories < 3) issues.push('au moins 3 catégories parmi : minuscules, majuscules, chiffres, caractères spéciaux');
  return issues;
}

export function ChangePasswordPage() {
  const { user, changePassword, logout, booting } = useAuth();
  const navigate = useNavigate();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [busy, setBusy] = useState(false);

  if (booting) {
    return (
      <div className="full-screen-center">
        <div className="spinner-wrap">
          <div className="spinner" aria-hidden="true" />
          <span>Chargement…</span>
        </div>
      </div>
    );
  }
  if (!user) {
    return <Navigate to="/login" replace />;
  }

  const issues = passwordIssues(newPassword);

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (issues.length > 0) {
      setError({ status: 400, message: `Le nouveau mot de passe doit contenir ${issues.join(' et ')}.`, fieldErrors: {} });
      return;
    }
    if (newPassword !== confirmPassword) {
      setError({ status: 400, message: 'La confirmation ne correspond pas au nouveau mot de passe.', fieldErrors: {} });
      return;
    }
    if (newPassword === currentPassword) {
      setError({ status: 400, message: 'Le nouveau mot de passe doit être différent du mot de passe actuel.', fieldErrors: {} });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await changePassword(currentPassword, newPassword);
      navigate('/dashboard', { replace: true });
    } catch (err) {
      setError(toApiError(err));
      setBusy(false);
    }
  };

  return (
    <div className="full-screen-center" style={{ padding: 20 }}>
      <ThemeToggle className="topbar__icon-btn auth-panel__theme" />
      <div className="auth-card" style={{ maxWidth: 460 }}>
        <div className="row" style={{ marginBottom: 14 }}>
          <span className="avatar avatar--lg" aria-hidden="true">
            <Icon name="key" size={18} />
          </span>
          <div>
            <h2 style={{ fontSize: '1.25rem' }}>Changer mon mot de passe</h2>
            <div className="small muted">{user.email}</div>
          </div>
        </div>

        {user.mustChangePassword && (
          <div className="alert alert-warning" style={{ marginBottom: 16 }}>
            <Icon name="alertTriangle" size={18} className="alert__icon" />
            <div>
              Votre mot de passe est temporaire. Pour des raisons de sécurité, vous devez le remplacer avant d’accéder à
              l’application.
            </div>
          </div>
        )}

        <form onSubmit={handleSubmit} noValidate className="stack" style={{ gap: 14 }}>
          {error && (
            <div className="alert alert-error" role="alert">
              <Icon name="alertCircle" size={18} className="alert__icon" />
              <div>{error.message}</div>
            </div>
          )}
          <div className="field">
            <label htmlFor="current-password">Mot de passe actuel</label>
            <input
              id="current-password"
              type="password"
              autoComplete="current-password"
              value={currentPassword}
              onChange={(event) => setCurrentPassword(event.target.value)}
              required
              autoFocus
            />
          </div>
          <div className="field">
            <label htmlFor="new-password">Nouveau mot de passe</label>
            <input
              id="new-password"
              type="password"
              autoComplete="new-password"
              value={newPassword}
              onChange={(event) => setNewPassword(event.target.value)}
              required
            />
            <span className="field__hint">
              12 caractères minimum, avec au moins 3 catégories : minuscules, majuscules, chiffres, caractères spéciaux.
            </span>
            {newPassword.length > 0 && issues.length > 0 && (
              <span className="field__error">Manque : {issues.join(' ; ')}.</span>
            )}
          </div>
          <div className="field">
            <label htmlFor="confirm-password">Confirmer le nouveau mot de passe</label>
            <input
              id="confirm-password"
              type="password"
              autoComplete="new-password"
              value={confirmPassword}
              onChange={(event) => setConfirmPassword(event.target.value)}
              required
            />
            {confirmPassword.length > 0 && confirmPassword !== newPassword && (
              <span className="field__error">Les deux mots de passe ne correspondent pas.</span>
            )}
          </div>
          <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
            {busy ? 'Enregistrement…' : 'Enregistrer le nouveau mot de passe'}
          </button>
        </form>

        <div className="row-between" style={{ marginTop: 18 }}>
          {user.mustChangePassword ? (
            <span className="small muted">Vous ne pouvez pas accéder à l’application sans changer ce mot de passe.</span>
          ) : (
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => navigate(-1)}>
              ← Retour
            </button>
          )}
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={async () => {
              await logout();
              navigate('/login', { replace: true });
            }}
          >
            Se déconnecter
          </button>
        </div>
      </div>
    </div>
  );
}
