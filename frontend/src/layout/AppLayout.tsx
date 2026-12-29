import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate, useOutletContext } from 'react-router-dom';
import { api } from '../shared/api/client';
import { useAuth } from '../shared/auth/AuthContext';
import { Icon, type IconName } from '../shared/components/Icon';
import { ThemeToggle } from '../shared/components/ThemeToggle';
import { initials, roleLabel } from '../shared/lib/format';
import { useTheme } from '../shared/theme/ThemeContext';

interface NavItem {
  to: string;
  label: string;
  icon: IconName;
  perms?: string[];
  end?: boolean;
}

interface NavSection {
  title: string;
  items: NavItem[];
}

export interface LayoutContext {
  refreshUnread: () => void;
}

export function useLayout(): LayoutContext {
  return useOutletContext<LayoutContext>();
}

function buildNavigation(hasPerm: (perm: string) => boolean, hasAnyPerm: (perms: string[]) => boolean): NavSection[] {
  const sections: NavSection[] = [];

  sections.push({
    title: 'Mon espace',
    items: [
      { to: '/dashboard', label: 'Tableau de bord', icon: 'dashboard' },
      { to: '/profile', label: 'Mon profil', icon: 'user', perms: ['employee:read:self'] },
      { to: '/leave', label: 'Mes congés', icon: 'calendar', perms: ['leave:read:self'], end: true },
      { to: '/attendance', label: 'Mon pointage', icon: 'clock', perms: ['attendance:read:self'], end: true },
      { to: '/documents', label: 'Mes documents', icon: 'fileText', perms: ['document:read:self'], end: true },
      { to: '/notifications', label: 'Notifications', icon: 'bell' },
    ],
  });

  const encadrement: NavItem[] = [];
  if (hasAnyPerm(['employee:read:all', 'employee:read:team'])) {
    encadrement.push({
      to: '/employees',
      label: hasPerm('employee:read:all') ? 'Employés' : 'Mon équipe',
      icon: 'users',
    });
  }
  if (hasAnyPerm(['leave:review:manager', 'leave:review:hr', 'leave:manage', 'leave:read:all'])) {
    encadrement.push({
      to: '/leave/approvals',
      label: 'Validation des congés',
      icon: 'calendarCheck',
    });
  }
  if (hasAnyPerm(['attendance:read:team', 'attendance:read:all', 'attendance:correct', 'absence:manage'])) {
    encadrement.push({
      to: '/attendance/team',
      label: 'Suivi des présences',
      icon: 'calendar',
    });
  }
  if (hasAnyPerm(['document:read:all', 'document:process'])) {
    encadrement.push({
      to: '/documents/requests',
      label: 'Demandes de documents',
      icon: 'folderOpen',
    });
  }
  if (encadrement.length > 0) {
    sections.push({ title: 'Encadrement & RH', items: encadrement });
  }

  if (hasPerm('organization:read')) {
    sections.push({
      title: 'Organisation',
      items: [{ to: '/organization', label: 'Départements & postes', icon: 'building' }],
    });
  }

  const admin: NavItem[] = [];
  if (hasPerm('user:read')) admin.push({ to: '/admin/users', label: 'Utilisateurs', icon: 'users' });
  if (hasPerm('role:read')) admin.push({ to: '/admin/roles', label: 'Rôles & permissions', icon: 'shield' });
  if (hasPerm('setting:manage')) admin.push({ to: '/admin/settings', label: 'Paramètres', icon: 'settings' });
  if (hasPerm('audit:read')) admin.push({ to: '/admin/audit', label: 'Journal d’audit', icon: 'scroll' });
  if (admin.length > 0) {
    sections.push({ title: 'Administration', items: admin });
  }

  return sections;
}

function pageTitleFor(pathname: string, sections: NavSection[]): string {
  const items = sections.flatMap((section) => section.items);
  const exact = items.find((item) => item.to === pathname);
  if (exact) return exact.label;
  const byPrefix = items
    .filter((item) => pathname.startsWith(`${item.to}/`))
    .sort((a, b) => b.to.length - a.to.length)[0];
  return byPrefix?.label ?? 'EMS';
}

export function AppLayout() {
  const { user, hasPerm, hasAnyPerm, logout } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const location = useLocation();
  const navigate = useNavigate();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [unread, setUnread] = useState(0);
  const menuRef = useRef<HTMLDivElement>(null);

  const sections = useMemo(() => buildNavigation(hasPerm, hasAnyPerm), [hasPerm, hasAnyPerm]);
  const visibleSections = useMemo(
    () =>
      sections
        .map((section) => ({
          ...section,
          items: section.items.filter((item) => !item.perms || hasAnyPerm(item.perms)),
        }))
        .filter((section) => section.items.length > 0),
    [sections, hasAnyPerm],
  );
  const title = useMemo(() => pageTitleFor(location.pathname, visibleSections), [location.pathname, visibleSections]);

  const refreshUnread = useCallback(() => {
    api
      .get<{ count: number }>('/notifications/unread-count')
      .then((response) => setUnread(response.data.count ?? 0))
      .catch(() => undefined);
  }, []);

  useEffect(() => {
    refreshUnread();
    const interval = window.setInterval(refreshUnread, 30000);
    const onFocus = () => refreshUnread();
    window.addEventListener('focus', onFocus);
    return () => {
      window.clearInterval(interval);
      window.removeEventListener('focus', onFocus);
    };
  }, [refreshUnread]);

  useEffect(() => {
    setSidebarOpen(false);
    setMenuOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    if (!menuOpen) return;
    const handleClick = (event: MouseEvent) => {
      if (menuRef.current && !menuRef.current.contains(event.target as Node)) {
        setMenuOpen(false);
      }
    };
    document.addEventListener('mousedown', handleClick);
    return () => document.removeEventListener('mousedown', handleClick);
  }, [menuOpen]);

  const handleLogout = async () => {
    await logout();
    navigate('/login', { replace: true, state: null });
  };

  const displayName = user ? user.email.split('@')[0] : '';

  return (
    <div className="app-shell">
      {sidebarOpen && (
        <div
          className="modal-backdrop"
          style={{ zIndex: 35 }}
          role="presentation"
          onMouseDown={() => setSidebarOpen(false)}
        />
      )}
      <aside className={`sidebar${sidebarOpen ? ' open' : ''}`} aria-label="Navigation principale">
        <div className="sidebar__brand">
          <div className="sidebar__logo">EMS</div>
          <div>
            <div>Employee Manager</div>
            <div className="sidebar__brand-sub">Gestion RH</div>
          </div>
        </div>
        <nav className="sidebar__nav">
          {visibleSections.map((section) => (
            <div key={section.title}>
              <div className="sidebar__section">{section.title}</div>
              {section.items.map((item) => (
                <NavLink
                  key={item.to}
                  to={item.to}
                  end={item.end}
                  className={({ isActive }) => `sidebar__link${isActive ? ' active' : ''}`}
                >
                  <span className="sidebar__icon" aria-hidden="true">
                    <Icon name={item.icon} size={18} />
                  </span>
                  <span>{item.label}</span>
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        <div className="sidebar__footer">EMS v1.0 · © {new Date().getFullYear()}</div>
      </aside>

      <div className="app-main">
        <header className="topbar">
          <div className="topbar__left">
            <button
              type="button"
              className="topbar__icon-btn sidebar-toggle"
              aria-label="Ouvrir le menu"
              onClick={() => setSidebarOpen((open) => !open)}
            >
              <Icon name="menu" size={19} />
            </button>
            <div className="topbar__title">{title}</div>
          </div>
          <div className="topbar__right">
            <ThemeToggle />
            <button
              type="button"
              className="topbar__icon-btn"
              aria-label={`Notifications${unread > 0 ? ` (${unread} non lues)` : ''}`}
              title="Notifications"
              onClick={() => navigate('/notifications')}
            >
              <Icon name="bell" size={18} />
              {unread > 0 && <span className="topbar__badge">{unread > 99 ? '99+' : unread}</span>}
            </button>
            <div className="menu" ref={menuRef}>
              <button
                type="button"
                className="topbar__user"
                aria-haspopup="menu"
                aria-expanded={menuOpen}
                onClick={() => setMenuOpen((open) => !open)}
                style={{ cursor: 'pointer' }}
              >
                <span className="avatar">{initials(displayName)}</span>
                <span className="topbar__user-meta">
                  <span className="topbar__user-name">{displayName}</span>
                  <span className="topbar__user-role">{roleLabel(user?.roleCode)}</span>
                </span>
                <Icon name="chevronDown" size={15} className="muted" />
              </button>
              {menuOpen && (
                <div className="menu__list" role="menu">
                  <div style={{ padding: '8px 10px', borderBottom: '1px solid var(--color-border)', marginBottom: 4 }}>
                    <div style={{ fontWeight: 600, fontSize: '0.85rem' }}>{displayName}</div>
                    <div className="small muted">{user?.email}</div>
                  </div>
                  {hasPerm('employee:read:self') && (
                    <NavLink to="/profile" className="menu__item" role="menuitem">
                      <Icon name="user" size={16} /> Mon profil
                    </NavLink>
                  )}
                  <NavLink to="/change-password" className="menu__item" role="menuitem">
                    <Icon name="key" size={16} /> Changer le mot de passe
                  </NavLink>
                  <button
                    type="button"
                    className="menu__item"
                    role="menuitem"
                    onClick={() => {
                      toggleTheme();
                      setMenuOpen(false);
                    }}
                  >
                    <Icon name={theme === 'dark' ? 'sun' : 'moon'} size={16} />
                    {theme === 'dark' ? 'Mode clair' : 'Mode sombre'}
                  </button>
                  <button type="button" className="menu__item danger" role="menuitem" onClick={handleLogout}>
                    <Icon name="logout" size={16} /> Se déconnecter
                  </button>
                </div>
              )}
            </div>
          </div>
        </header>
        <main className="content">
          <Outlet context={{ refreshUnread } satisfies LayoutContext} />
        </main>
      </div>
    </div>
  );
}
