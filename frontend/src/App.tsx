import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider, RequireAuth, RequirePermission } from './shared/auth/AuthContext';
import { AppLayout } from './layout/AppLayout';
import { LoginPage } from './features/auth/LoginPage';
import { ChangePasswordPage } from './features/auth/ChangePasswordPage';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { ProfilePage } from './features/profile/ProfilePage';
import { MyLeavePage } from './features/leave/MyLeavePage';
import { LeaveApprovalsPage } from './features/leave/LeaveApprovalsPage';
import { MyAttendancePage } from './features/attendance/MyAttendancePage';
import { TeamAttendancePage } from './features/attendance/TeamAttendancePage';
import { MyDocumentsPage } from './features/documents/MyDocumentsPage';
import { DocumentRequestsPage } from './features/documents/DocumentRequestsPage';
import { NotificationsPage } from './features/notifications/NotificationsPage';
import { EmployeesPage } from './features/employees/EmployeesPage';
import { EmployeeFormPage } from './features/employees/EmployeeFormPage';
import { EmployeeDetailPage } from './features/employees/EmployeeDetailPage';
import { OrganizationPage } from './features/organization/OrganizationPage';
import { UsersPage } from './features/admin/UsersPage';
import { RolesPage } from './features/admin/RolesPage';
import { SettingsPage } from './features/admin/SettingsPage';
import { AuditPage } from './features/admin/AuditPage';
import { NotFoundPage } from './features/NotFoundPage';

export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/change-password" element={<ChangePasswordPage />} />

          <Route
            element={
              <RequireAuth>
                <AppLayout />
              </RequireAuth>
            }
          >
            <Route path="/" element={<Navigate to="/dashboard" replace />} />
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route
              path="/profile"
              element={
                <RequirePermission perms={['employee:read:self']}>
                  <ProfilePage />
                </RequirePermission>
              }
            />

            <Route
              path="/leave"
              element={
                <RequirePermission perms={['leave:read:self']}>
                  <MyLeavePage />
                </RequirePermission>
              }
            />
            <Route
              path="/leave/approvals"
              element={
                <RequirePermission perms={['leave:review:manager', 'leave:review:hr', 'leave:manage', 'leave:read:all']}>
                  <LeaveApprovalsPage />
                </RequirePermission>
              }
            />

            <Route
              path="/attendance"
              element={
                <RequirePermission perms={['attendance:read:self']}>
                  <MyAttendancePage />
                </RequirePermission>
              }
            />
            <Route
              path="/attendance/team"
              element={
                <RequirePermission perms={['attendance:read:team', 'attendance:read:all', 'attendance:correct', 'absence:manage']}>
                  <TeamAttendancePage />
                </RequirePermission>
              }
            />

            <Route
              path="/documents"
              element={
                <RequirePermission perms={['document:read:self']}>
                  <MyDocumentsPage />
                </RequirePermission>
              }
            />
            <Route
              path="/documents/requests"
              element={
                <RequirePermission perms={['document:read:all', 'document:process']}>
                  <DocumentRequestsPage />
                </RequirePermission>
              }
            />

            <Route path="/notifications" element={<NotificationsPage />} />

            <Route
              path="/employees"
              element={
                <RequirePermission perms={['employee:read:all', 'employee:read:team']}>
                  <EmployeesPage />
                </RequirePermission>
              }
            />
            <Route
              path="/employees/new"
              element={
                <RequirePermission perms={['employee:manage']}>
                  <EmployeeFormPage />
                </RequirePermission>
              }
            />
            <Route
              path="/employees/:id"
              element={
                <RequirePermission perms={['employee:read:all', 'employee:read:team']}>
                  <EmployeeDetailPage />
                </RequirePermission>
              }
            />
            <Route
              path="/employees/:id/edit"
              element={
                <RequirePermission perms={['employee:manage']}>
                  <EmployeeFormPage />
                </RequirePermission>
              }
            />

            <Route
              path="/organization"
              element={
                <RequirePermission perms={['organization:read']}>
                  <OrganizationPage />
                </RequirePermission>
              }
            />

            <Route
              path="/admin/users"
              element={
                <RequirePermission perms={['user:read']}>
                  <UsersPage />
                </RequirePermission>
              }
            />
            <Route
              path="/admin/roles"
              element={
                <RequirePermission perms={['role:read']}>
                  <RolesPage />
                </RequirePermission>
              }
            />
            <Route
              path="/admin/settings"
              element={
                <RequirePermission perms={['setting:manage']}>
                  <SettingsPage />
                </RequirePermission>
              }
            />
            <Route
              path="/admin/audit"
              element={
                <RequirePermission perms={['audit:read']}>
                  <AuditPage />
                </RequirePermission>
              }
            />

            <Route path="*" element={<NotFoundPage />} />
          </Route>
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  );
}
