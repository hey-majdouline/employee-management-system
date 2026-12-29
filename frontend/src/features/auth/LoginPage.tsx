import { useState, type FormEvent } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { toApiError, type ApiErrorInfo } from '../../shared/api/apiError';
import { useAuth } from '../../shared/auth/AuthContext';
import { Icon, type IconName } from '../../shared/components/Icon';
import { ThemeToggle } from '../../shared/components/ThemeToggle';

const HERO_FEATURES: { icon: IconName; label: string }[] = [
  { icon: 'users', label: 'Gestion des employés, départements et postes' },
  { icon: 'calendarCheck', label: 'Workflow de congés : validation manager puis RH' },
  { icon: 'clock', label: 'Pointage, retards et absences justifiées' },
  { icon: 'fileText', label: 'Attestations administratives générées en PDF' },
  { icon: 'dashboard', label: 'Tableaux de bord par rôle et journal d’audit' },
];

export function LoginPage() {
  const { user, login } = useAuth();
  const location = useLocation();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [error, setError] = useState<ApiErrorInfo | null>(null);
  const [busy, setBusy] = useState(false);

  const from = (location.state as { from?: string } | null)?.from;
  const target = from && from !== '/login' && !from.startsWith('/change-password') ? from : '/dashboard';

  if (user) {
    return <Navigate to={user.mustChangePassword ? '/change-password' : target} replace />;
  }

  const handleSubmit = async (event: FormEvent) => {
    event.preventDefault();
    if (!email.trim() || !password) {
      setError({ status: 400, message: 'Veuillez saisir votre e-mail et votre mot de passe.', fieldErrors: {} });
      return;
    }
    setBusy(true);
    setError(null);
    try {
      await login(email.trim(), password);
    } catch (err) {
      setError(toApiError(err));
      setBusy(false);
    }
  };

  return (
    <div className="auth-shell">
      <section className="auth-hero">
        <div className="auth-hero__backdrop" aria-hidden="true" />
        <div className="auth-hero__brand">
          <span className="auth-hero__logo">EMS</span>
          <span>Employee Management System</span>
        </div>
        <div className="auth-hero__content">
          <p className="auth-hero__eyebrow">Espace RH · Maroc</p>
          <h1>La gestion RH, simple et centralisée.</h1>
          <p>
            Employés, congés, pointage, absences et documents administratifs : un espace unique pour toute l’entreprise.
          </p>
          <ul className="auth-hero__features">
            {HERO_FEATURES.map((feature) => (
              <li key={feature.label}>
                <span className="auth-hero__feature-icon" aria-hidden="true">
                  <Icon name={feature.icon} size={16} />
                </span>
                {feature.label}
              </li>
            ))}
          </ul>
        </div>
        <div className="auth-hero__footer">© {new Date().getFullYear()} EMS · Projet de gestion des employés</div>
      </section>

      <section className="auth-panel">
        <ThemeToggle className="topbar__icon-btn auth-panel__theme" />
        <div className="auth-card">
          <h2>Connexion</h2>
          <p className="auth-card__subtitle">Accédez à votre espace avec votre e-mail professionnel.</p>

          <form onSubmit={handleSubmit} noValidate className="stack" style={{ gap: 14 }}>
            {error && (
              <div className="alert alert-error" role="alert">
                <Icon name="alertCircle" size={18} className="alert__icon" />
                <div>{error.message}</div>
              </div>
            )}
            <div className="field">
              <label htmlFor="login-email">E-mail professionnel</label>
              <input
                id="login-email"
                type="email"
                autoComplete="username"
                placeholder="prenom.nom@entreprise.ma"
                value={email}
                onChange={(event) => setEmail(event.target.value)}
                autoFocus
                required
              />
            </div>
            <div className="field">
              <label htmlFor="login-password">Mot de passe</label>
              <div style={{ position: 'relative' }}>
                <input
                  id="login-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="current-password"
                  placeholder="••••••••••••"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  required
                  style={{ paddingRight: 44 }}
                />
                <button
                  type="button"
                  className="icon-btn"
                  style={{ position: 'absolute', right: 4, top: '50%', transform: 'translateY(-50%)' }}
                  onClick={() => setShowPassword((visible) => !visible)}
                  aria-label={showPassword ? 'Masquer le mot de passe' : 'Afficher le mot de passe'}
                  title={showPassword ? 'Masquer' : 'Afficher'}
                >
                  <Icon name={showPassword ? 'eyeOff' : 'eye'} size={18} />
                </button>
              </div>
            </div>
            <button type="submit" className="btn btn-primary btn-lg btn-block" disabled={busy}>
              {busy ? 'Connexion en cours…' : 'Se connecter'}
            </button>
          </form>

          {import.meta.env.DEV && (
            <div className="auth-demo">
              <strong>Comptes de démonstration (développement)</strong>
              <div>
                Admin : <span className="mono">admin@ems.local</span> / <span className="mono">Admin@123456</span>
              </div>
              <div>
                RH : <span className="mono">rh@ems.local</span> · Manager : <span className="mono">manager@ems.local</span> ·
                Employé : <span className="mono">employe@ems.local</span>
              </div>
              <div>
                Mot de passe des comptes de démo : <span className="mono">Demo@123456</span> (nécessite{' '}
                <span className="mono">EMS_DEMO_DATA=true</span>)
              </div>
            </div>
          )}
        </div>
      </section>
    </div>
  );
}
