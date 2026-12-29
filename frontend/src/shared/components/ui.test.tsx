import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { LEAVE_STATUS } from '../lib/format';
import { Alert, Badge, EmptyState, ErrorAlert, Pagination, StatusBadge, TempPasswordDialog } from './ui';

describe('composants UI partagés', () => {
  it('StatusBadge affiche le libellé et la tonalité du statut', () => {
    render(<StatusBadge meta={LEAVE_STATUS.APPROVED} />);
    const badge = screen.getByText('Approuvée');
    expect(badge).toHaveClass('badge', 'badge-success');
  });

  it('StatusBadge retombe sur un badge neutre sans métadonnée', () => {
    render(<StatusBadge meta={undefined} fallback="Inconnu" />);
    expect(screen.getByText('Inconnu')).toHaveClass('badge');
  });

  it('Badge applique la tonalité demandée', () => {
    render(<Badge tone="danger">Refusée</Badge>);
    expect(screen.getByText('Refusée')).toHaveClass('badge-danger');
  });

  it('Alert utilise role=alert pour les erreurs', () => {
    render(<Alert tone="error">Erreur critique</Alert>);
    expect(screen.getByRole('alert')).toHaveTextContent('Erreur critique');
  });

  it('ErrorAlert ne rend rien pour une erreur nulle', () => {
    const { container } = render(<ErrorAlert error={null} />);
    expect(container).toBeEmptyDOMElement();
  });

  it('EmptyState affiche une icône SVG et non un emoji', () => {
    const { container } = render(<EmptyState icon="inbox" title="Aucun élément" />);
    expect(container.querySelector('svg.icon')).not.toBeNull();
    expect(container.textContent).toBe('Aucun élément');
  });

  it('Pagination calcule la plage affichée et navigue', () => {
    const onChange = vi.fn();
    render(<Pagination page={0} size={10} totalElements={25} totalPages={3} onChange={onChange} />);
    expect(screen.getByText('1–10 sur 25')).toBeInTheDocument();
    expect(screen.getByText('Page 1 / 3')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /précédent/i })).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: /suivant/i }));
    expect(onChange).toHaveBeenCalledWith(1);
  });

  it('Pagination est masquée quand il n’y a aucun élément', () => {
    const { container } = render(
      <Pagination page={0} size={10} totalElements={0} totalPages={0} onChange={() => undefined} />,
    );
    expect(container).toBeEmptyDOMElement();
  });

  it('TempPasswordDialog affiche le mot de passe temporaire une seule fois à la demande', () => {
    render(
      <TempPasswordDialog
        open
        title="Compte créé"
        password="Tmp#Passw0rd!42"
        message="Communiquez-le à l’utilisateur."
        onClose={() => undefined}
      />,
    );
    expect(screen.getByRole('dialog', { name: 'Compte créé' })).toBeInTheDocument();
    expect(screen.getByTestId('temp-password')).toHaveTextContent('Tmp#Passw0rd!42');
  });
});
