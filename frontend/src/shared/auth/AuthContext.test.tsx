import { beforeEach, describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import { AuthProvider, RequireAuth, useAuth } from './AuthContext';
import { LoginPage } from '../../features/auth/LoginPage';
import { ThemeProvider } from '../theme/ThemeContext';
import type { MeResponse } from '../../types/api';

const mocks = vi.hoisted(() => ({
  apiGet: vi.fn(),
  apiPost: vi.fn(),
  rawPost: vi.fn(),
  refreshSession: vi.fn(),
}));

vi.mock('../api/client', () => ({
  api: { get: mocks.apiGet, post: mocks.apiPost },
  rawApi: { post: mocks.rawPost },
  onSessionExpired: vi.fn(() => () => undefined),
  refreshSession: mocks.refreshSession,
  tokenStore: { get: vi.fn(), set: vi.fn() },
}));

const rhUser: MeResponse = {
  id: 1,
  email: 'rh@ems.local',
  roleCode: 'HR',
  roleName: 'Responsable RH',
  mustChangePassword: false,
  employeeId: 2,
  permissions: ['attendance:read:self'],
};

const managerUser: MeResponse = {
  id: 2,
  email: 'manager@ems.local',
  roleCode: 'MANAGER',
  roleName: 'Manager',
  mustChangePassword: false,
  employeeId: 3,
  permissions: ['attendance:read:self'],
};

function AttendanceStub() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  return (
    <div>
      <div>page-attendance</div>
      <div>{user?.roleCode}</div>
      <button
        type="button"
        onClick={async () => {
          await logout();
          navigate('/login', { replace: true, state: null });
        }}
      >
        Se déconnecter
      </button>
    </div>
  );
}

function LoginStateProbe() {
  const location = useLocation();
  return <div data-testid="login-state">{JSON.stringify(location.state ?? null)}</div>;
}

function renderApp(initialPath: string) {
  return render(
    <ThemeProvider>
      <MemoryRouter initialEntries={[initialPath]}>
        <AuthProvider>
          <Routes>
            <Route
              path="/login"
              element={
                <>
                  <LoginPage />
                  <LoginStateProbe />
                </>
              }
            />
            <Route
              path="/dashboard"
              element={
                <RequireAuth>
                  <div>page-dashboard</div>
                </RequireAuth>
              }
            />
            <Route
              path="/attendance"
              element={
                <RequireAuth>
                  <AttendanceStub />
                </RequireAuth>
              }
            />
          </Routes>
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

async function submitLogin(email: string, password: string) {
  fireEvent.change(screen.getByLabelText('E-mail professionnel'), { target: { value: email } });
  fireEvent.change(screen.getByLabelText('Mot de passe'), { target: { value: password } });
  fireEvent.click(screen.getByRole('button', { name: 'Se connecter' }));
}

describe('AuthContext — redirection après connexion', () => {
  let currentUser: MeResponse;

  beforeEach(() => {
    window.localStorage.clear();
    mocks.apiGet.mockReset();
    mocks.apiPost.mockReset();
    mocks.rawPost.mockReset();
    mocks.refreshSession.mockReset();
    currentUser = rhUser;
    mocks.apiGet.mockImplementation((url: string) =>
      Promise.resolve({ data: url === '/auth/me' ? currentUser : {} }),
    );
    mocks.apiPost.mockResolvedValue({ data: {} });
    mocks.rawPost.mockResolvedValue({ data: { accessToken: 'token', expiresIn: 900 } });
  });

  it('après déconnexion depuis une page RH puis connexion manager, ouvre le tableau de bord', async () => {
    mocks.refreshSession.mockResolvedValue('token-rh');
    renderApp('/attendance');

    await screen.findByText('page-attendance');

    fireEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));
    await screen.findByLabelText('E-mail professionnel');

    // La déconnexion explicite ne doit pas mémoriser la page d'origine.
    expect(screen.getByTestId('login-state')).toHaveTextContent('null');

    currentUser = managerUser;
    await submitLogin('manager@ems.local', 'Demo@123456');

    await screen.findByText('page-dashboard');
    expect(screen.queryByText('page-attendance')).not.toBeInTheDocument();
  });

  it('conserve la page demandée pour un lien profond ouvert sans être connecté', async () => {
    mocks.refreshSession.mockResolvedValue(null);
    renderApp('/attendance');

    await screen.findByLabelText('E-mail professionnel');
    expect(screen.getByTestId('login-state')).toHaveTextContent('"/attendance"');

    await submitLogin('rh@ems.local', 'Demo@123456');

    await waitFor(() => expect(screen.getByText('page-attendance')).toBeInTheDocument());
  });
});
