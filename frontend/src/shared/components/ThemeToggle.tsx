import { Icon } from './Icon';
import { useTheme } from '../theme/ThemeContext';

interface ThemeToggleProps {
  className?: string;
}

/** Bouton de bascule mode clair / mode sombre (icône lune en clair, soleil en sombre). */
export function ThemeToggle({ className = 'topbar__icon-btn' }: ThemeToggleProps) {
  const { theme, toggleTheme } = useTheme();
  const isDark = theme === 'dark';
  const label = isDark ? 'Activer le mode clair' : 'Activer le mode sombre';

  return (
    <button type="button" className={className} onClick={toggleTheme} aria-label={label} title={label}>
      <Icon name={isDark ? 'sun' : 'moon'} size={18} />
    </button>
  );
}
