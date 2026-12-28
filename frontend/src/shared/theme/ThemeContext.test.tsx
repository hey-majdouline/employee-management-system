import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/react';
import { THEME_STORAGE_KEY, ThemeProvider } from './ThemeContext';
import { ThemeToggle } from '../components/ThemeToggle';

function renderToggle() {
  return render(
    <ThemeProvider>
      <ThemeToggle />
    </ThemeProvider>,
  );
}

describe('thème clair / sombre', () => {
  beforeEach(() => {
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  afterEach(() => {
    window.localStorage.clear();
    delete document.documentElement.dataset.theme;
  });

  it('démarre en mode clair par défaut puis bascule en mode sombre', () => {
    renderToggle();

    expect(document.documentElement.dataset.theme).toBe('light');
    const button = screen.getByRole('button', { name: 'Activer le mode sombre' });

    fireEvent.click(button);

    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(window.localStorage.getItem(THEME_STORAGE_KEY)).toBe('dark');
    expect(screen.getByRole('button', { name: 'Activer le mode clair' })).toBeInTheDocument();
  });

  it('restaure le thème sombre enregistré par l’utilisateur', () => {
    window.localStorage.setItem(THEME_STORAGE_KEY, 'dark');

    renderToggle();

    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(screen.getByRole('button', { name: 'Activer le mode clair' })).toBeInTheDocument();
  });

  it('permet de revenir au mode clair et mémorise le choix', () => {
    window.localStorage.setItem(THEME_STORAGE_KEY, 'dark');

    renderToggle();
    fireEvent.click(screen.getByRole('button', { name: 'Activer le mode clair' }));

    expect(document.documentElement.dataset.theme).toBe('light');
    expect(window.localStorage.getItem(THEME_STORAGE_KEY)).toBe('light');
  });
});
