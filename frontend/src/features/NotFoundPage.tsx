import { Link } from 'react-router-dom';

export function NotFoundPage() {
  return (
    <div className="stack" style={{ alignItems: 'center', textAlign: 'center', padding: '48px 16px' }}>
      <div style={{ fontSize: '3.4rem', lineHeight: 1 }} aria-hidden="true">
        🧭
      </div>
      <h1 style={{ margin: 0 }}>Page introuvable</h1>
      <p className="muted" style={{ maxWidth: 460, margin: 0 }}>
        La page que vous cherchez n’existe pas, a été déplacée ou ne vous est pas accessible depuis votre espace.
      </p>
      <Link to="/dashboard" className="btn btn-primary">
        ← Retour au tableau de bord
      </Link>
    </div>
  );
}
