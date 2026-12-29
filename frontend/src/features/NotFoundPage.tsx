import { Link } from 'react-router-dom';
import { Icon } from '../shared/components/Icon';

export function NotFoundPage() {
  return (
    <div className="stack" style={{ alignItems: 'center', textAlign: 'center', padding: '48px 16px' }}>
      <div className="empty-state__icon" aria-hidden="true">
        <Icon name="compass" size={44} strokeWidth={1.5} />
      </div>
      <h1 style={{ margin: 0 }}>Page introuvable</h1>
      <p className="muted" style={{ maxWidth: 460, margin: 0 }}>
        La page que vous cherchez n’existe pas, a été déplacée ou ne vous est pas accessible depuis votre espace.
      </p>
      <Link to="/dashboard" className="btn btn-primary">
        <Icon name="arrowLeft" size={16} /> Retour au tableau de bord
      </Link>
    </div>
  );
}
