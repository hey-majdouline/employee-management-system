/* ============================================================
   Types partagés — miroir des DTOs du backend (contrat /api/v1)
   ============================================================ */

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface MessageResponse {
  message: string;
}

/* ----------------------------- Auth & comptes ----------------------------- */

export interface MeResponse {
  id: number;
  email: string;
  roleCode: string;
  roleName: string;
  mustChangePassword: boolean;
  employeeId: number | null;
  permissions: string[];
}

export interface UserResponse {
  id: number;
  email: string;
  roleCode: string;
  roleName: string;
  enabled: boolean;
  mustChangePassword: boolean;
  locked: boolean;
  lastLoginAt: string | null;
  createdAt: string;
}

export interface LoginResponse {
  accessToken: string;
  expiresIn: number;
  user: UserResponse;
}

export interface CreatedUserResponse {
  user: UserResponse;
  temporaryPassword: string;
  message: string;
}

export interface ResetPasswordResponse {
  userId: number;
  temporaryPassword: string;
  message: string;
}

export interface PermissionResponse {
  id: number;
  code: string;
  description: string;
}

export interface RoleResponse {
  id: number;
  code: string;
  name: string;
  description: string;
  permissions: string[];
}

/* ------------------------------- Organisation ----------------------------- */

export interface DepartmentResponse {
  id: number;
  code: string;
  name: string;
  description: string | null;
  active: boolean;
}

export interface PositionResponse {
  id: number;
  code: string;
  title: string;
  description: string | null;
  active: boolean;
}

export interface HolidayResponse {
  id: number;
  date: string;
  name: string;
}

export interface SettingResponse {
  key: string;
  value: string;
  type: string;
  description: string | null;
}

/* --------------------------------- Employés -------------------------------- */

export type EmployeeStatus = 'ACTIVE' | 'ARCHIVED';
export type Gender = 'MALE' | 'FEMALE' | 'UNSPECIFIED';

export interface EmployeeResponse {
  id: number;
  userId: number;
  email: string;
  employeeNumber: string;
  firstName: string;
  lastName: string;
  fullName: string;
  dateOfBirth: string | null;
  placeOfBirth: string | null;
  nationality: string | null;
  gender: Gender | null;
  phone: string | null;
  personalEmail: string | null;
  address: string | null;
  city: string | null;
  postalCode: string | null;
  hireDate: string;
  endDate: string | null;
  departmentId: number;
  departmentName: string;
  positionId: number;
  positionTitle: string;
  managerId: number | null;
  managerName: string | null;
  baseSalary: number | null;
  status: EmployeeStatus;
  archivedAt: string | null;
  createdAt: string;
}

export interface CreatedEmployeeResponse {
  employee: EmployeeResponse;
  temporaryPassword: string;
  message: string;
}

/* ----------------------------------- Congés -------------------------------- */

export type LeaveStatus =
  | 'PENDING_MANAGER'
  | 'PENDING_HR'
  | 'APPROVED'
  | 'REJECTED_BY_MANAGER'
  | 'REJECTED_BY_HR'
  | 'CANCELLED';

export interface LeaveTypeResponse {
  id: number;
  code: string;
  name: string;
  description: string | null;
  paid: boolean;
  deductsBalance: boolean;
  requiresJustification: boolean;
  defaultAnnualEntitlement: number;
  active: boolean;
}

export interface BalanceResponse {
  id: number;
  employeeId: number;
  employeeName: string;
  leaveTypeId: number;
  leaveTypeCode: string;
  leaveTypeName: string;
  year: number;
  entitledDays: number;
  carriedOverDays: number;
  usedDays: number;
  remainingDays: number;
  deductsBalance: boolean;
}

export interface LeaveRequestResponse {
  id: number;
  employeeId: number;
  employeeName: string;
  leaveTypeId: number;
  leaveTypeCode: string;
  leaveTypeName: string;
  startDate: string;
  endDate: string;
  workingDays: number;
  reason: string | null;
  status: LeaveStatus;
  managerId: number | null;
  managerName: string | null;
  managerReviewedBy: number | null;
  managerComment: string | null;
  managerReviewedAt: string | null;
  hrReviewedBy: number | null;
  hrComment: string | null;
  hrReviewedAt: string | null;
  cancelledBy: number | null;
  cancelledAt: string | null;
  cancellationReason: string | null;
  createdAt: string;
  version: number;
}

export interface LeaveHistoryResponse {
  id: number;
  action: string;
  fromStatus: LeaveStatus | null;
  toStatus: LeaveStatus | null;
  actorUserId: number | null;
  actorEmail: string | null;
  comment: string | null;
  createdAt: string;
}

/* ------------------------------ Pointage & absences ------------------------ */

export type AttendanceStatus = 'OPEN' | 'PRESENT' | 'INCOMPLETE';

export interface AttendanceResponse {
  id: number;
  employeeId: number;
  employeeName: string;
  workDate: string;
  checkInAt: string | null;
  checkOutAt: string | null;
  status: AttendanceStatus;
  lateMinutes: number;
  earlyLeaveMinutes: number;
  workedMinutes: number | null;
  corrected: boolean;
}

export interface CorrectionResponse {
  id: number;
  attendanceId: number;
  correctedBy: number;
  correctedByEmail: string | null;
  oldCheckInAt: string | null;
  oldCheckOutAt: string | null;
  newCheckInAt: string | null;
  newCheckOutAt: string | null;
  oldStatus: string | null;
  newStatus: string | null;
  reason: string;
  createdAt: string;
}

export type AbsenceType = 'JUSTIFIED' | 'UNJUSTIFIED';
export type AbsenceSource = 'AUTO' | 'MANUAL';
export type AbsenceJustificationStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface AbsenceResponse {
  id: number;
  employeeId: number;
  employeeName: string;
  startDate: string;
  endDate: string;
  type: AbsenceType;
  source: AbsenceSource;
  reason: string | null;
  recordedBy: number | null;
  createdAt: string;
  justificationStatus: AbsenceJustificationStatus | null;
  justificationReason: string | null;
  justificationSubmittedAt: string | null;
  justificationReviewedBy: number | null;
  justificationReviewedAt: string | null;
  justificationReviewComment: string | null;
  justificationAttachmentName: string | null;
  justificationAttachmentType: string | null;
  justificationAttachmentSize: number | null;
}

/* --------------------------------- Documents ------------------------------- */

export type DocumentStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';

export interface DocumentTypeResponse {
  id: number;
  code: string;
  name: string;
  description: string | null;
  requiresArchivedEmployee: boolean;
}

export interface AdministrativeDocumentResponse {
  id: number;
  referenceNumber: string;
  fileName: string;
  fileSize: number | null;
  generatedAt: string;
}

export interface DocumentRequestResponse {
  id: number;
  employeeId: number;
  employeeName: string;
  documentTypeId: number;
  documentTypeCode: string;
  documentTypeName: string;
  status: DocumentStatus;
  purpose: string | null;
  addressedTo: string | null;
  attendanceFrom: string | null;
  attendanceTo: string | null;
  processedBy: number | null;
  processedAt: string | null;
  decisionComment: string | null;
  createdAt: string;
  document: AdministrativeDocumentResponse | null;
}

/* ------------------------------- Notifications ----------------------------- */

export interface NotificationResponse {
  id: number;
  type: string;
  title: string;
  message: string;
  resourceType: string | null;
  resourceId: number | null;
  readAt: string | null;
  createdAt: string;
}

/* ---------------------------------- Audit ---------------------------------- */

export interface AuditLogResponse {
  id: number;
  actorUserId: number | null;
  actorEmail: string | null;
  action: string;
  entityType: string | null;
  entityId: number | null;
  oldValue: string | null;
  newValue: string | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: string;
}

/* -------------------------------- Dashboards ------------------------------- */

export interface MeDashboard {
  leaveBalances: {
    leave_type: string;
    leave_type_code: string;
    entitled_days: number;
    carried_over_days: number;
    used_days: number;
    remaining_days: number;
  }[];
  pendingLeaveRequests: number;
  approvedLeaveRequestsThisYear: number;
  attendanceThisMonth: { presentDays: number; lateDays: number; workedMinutes: number; openToday: number };
  todayAttendance: { id: number; check_in_at: string | null; check_out_at: string | null; status: string } | null;
  unreadNotifications: number;
  upcomingLeaves: { id: number; start_date: string; end_date: string; working_days: number; status: string; leave_type: string }[];
}

export interface TeamDashboard {
  headcount: number;
  pendingManagerApprovals: number;
  todayAttendance: { present: number; open: number; incomplete: number; onLeave: number; absent: number };
  absencesThisMonth: number;
  upcomingLeaves: { id: number; employee_name: string; start_date: string; end_date: string; status: string; leave_type: string }[];
  members: { id: number; full_name: string; department: string; position: string; attendance_status: string | null; on_leave: boolean }[];
}

export interface HrDashboard {
  totalActiveEmployees: number;
  totalArchivedEmployees: number;
  employeesByDepartment: { department: string; count: number }[];
  pendingHrApprovals: number;
  pendingDocuments: number;
  leaveRequestsByStatus: { status: string; count: number }[];
  documentsByStatus: { status: string; count: number }[];
  todayAttendance: { present: number; open: number; incomplete: number; onLeave: number; absent: number };
  unjustifiedAbsencesThisMonth: number;
  onLeaveToday: { employee_id: number; employee_name: string; department: string; start_date: string; end_date: string; leave_type: string }[];
}

export interface GlobalDashboard {
  totalUsers: number;
  usersByRole: { role: string; count: number }[];
  totalActiveEmployees: number;
  totalDepartments: number;
  totalPositions: number;
  leaveRequestsByStatus: { status: string; count: number }[];
  documentsByStatus: { status: string; count: number }[];
  absencesThisMonth: number;
  auditEventsTotal: number;
  attendanceToday: { status: string; count: number }[];
}
