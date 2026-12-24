package com.ems.dashboard;

import com.ems.common.exception.ApiException;
import com.ems.employee.TeamAccessService;
import com.ems.employee.entity.Employee;
import com.ems.settings.SettingsService;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Agrégats des tableaux de bord. Requêtes SQL en lecture seule (aucune donnée sensible salariale exposée).
 */
@Service
public class DashboardService {

    private final NamedParameterJdbcTemplate jdbc;
    private final SettingsService settingsService;
    private final TeamAccessService teamAccessService;

    public DashboardService(NamedParameterJdbcTemplate jdbc, SettingsService settingsService, TeamAccessService teamAccessService) {
        this.jdbc = jdbc;
        this.settingsService = settingsService;
        this.teamAccessService = teamAccessService;
    }

    private LocalDate today() {
        return LocalDate.now(settingsService.zone());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> me() {
        Employee employee = teamAccessService.requireCurrentEmployee();
        LocalDate today = today();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate yearStart = LocalDate.of(today.getYear(), 1, 1);
        LocalDate yearEnd = LocalDate.of(today.getYear(), 12, 31);
        Map<String, Object> result = new LinkedHashMap<>();

        List<Map<String, Object>> balances = jdbc.queryForList("""
                SELECT lt.name AS leave_type, lt.code AS leave_type_code, lb.entitled_days, lb.carried_over_days, lb.used_days,
                       (lb.entitled_days + lb.carried_over_days - lb.used_days) AS remaining_days
                FROM leave_balances lb JOIN leave_types lt ON lt.id = lb.leave_type_id
                WHERE lb.employee_id = :employeeId AND lb.year = :year
                ORDER BY lt.name
                """, new MapSqlParameterSource().addValue("employeeId", employee.getId()).addValue("year", today.getYear()));
        result.put("leaveBalances", balances);

        Map<String, Object> leaveCounts = jdbc.queryForMap("""
                SELECT
                  count(*) FILTER (WHERE status IN ('PENDING_MANAGER', 'PENDING_HR')) AS pending,
                  count(*) FILTER (WHERE status = 'APPROVED' AND start_date >= :yearStart AND start_date <= :yearEnd) AS approved_this_year
                FROM leave_requests WHERE employee_id = :employeeId
                """, new MapSqlParameterSource().addValue("employeeId", employee.getId())
                .addValue("yearStart", yearStart).addValue("yearEnd", yearEnd));
        result.put("pendingLeaveRequests", ((Number) leaveCounts.get("pending")).longValue());
        result.put("approvedLeaveRequestsThisYear", ((Number) leaveCounts.get("approved_this_year")).longValue());

        Map<String, Object> attendance = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE status = 'PRESENT') AS present_days,
                       count(*) FILTER (WHERE late_minutes > 0) AS late_days,
                       coalesce(sum(worked_minutes), 0) AS worked_minutes,
                       count(*) FILTER (WHERE work_date = :today AND status = 'OPEN') AS open_today
                FROM attendance_records
                WHERE employee_id = :employeeId AND work_date BETWEEN :monthStart AND :today
                """, new MapSqlParameterSource().addValue("employeeId", employee.getId())
                .addValue("monthStart", monthStart).addValue("today", today));
        result.put("attendanceThisMonth", Map.of(
                "presentDays", ((Number) attendance.get("present_days")).longValue(),
                "lateDays", ((Number) attendance.get("late_days")).longValue(),
                "workedMinutes", ((Number) attendance.get("worked_minutes")).longValue(),
                "openToday", ((Number) attendance.get("open_today")).longValue()));

        // Pointage du jour
        List<Map<String, Object>> todayRecord = jdbc.queryForList("""
                SELECT id, check_in_at, check_out_at, status FROM attendance_records
                WHERE employee_id = :employeeId AND work_date = :today
                """, new MapSqlParameterSource().addValue("employeeId", employee.getId()).addValue("today", today));
        result.put("todayAttendance", todayRecord.isEmpty() ? null : todayRecord.getFirst());

        Long unread = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = :userId AND read_at IS NULL",
                new MapSqlParameterSource("userId", employee.getUserId()), Long.class);
        result.put("unreadNotifications", unread == null ? 0 : unread);

        result.put("upcomingLeaves", jdbc.queryForList("""
                SELECT lr.id, lr.start_date, lr.end_date, lr.working_days, lr.status, lt.name AS leave_type
                FROM leave_requests lr JOIN leave_types lt ON lt.id = lr.leave_type_id
                WHERE lr.employee_id = :employeeId AND lr.end_date >= :today AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                ORDER BY lr.start_date LIMIT 5
                """, new MapSqlParameterSource().addValue("employeeId", employee.getId()).addValue("today", today)));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> team() {
        Employee manager = teamAccessService.requireCurrentEmployee();
        LocalDate today = today();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("managerId", manager.getId()).addValue("today", today)
                .addValue("monthStart", monthStart).addValue("monthEnd", monthEnd);
        Map<String, Object> result = new LinkedHashMap<>();

        Long headcount = jdbc.queryForObject("SELECT count(*) FROM employees WHERE manager_id = :managerId AND status = 'ACTIVE'", params, Long.class);
        result.put("headcount", headcount == null ? 0 : headcount);

        Long pending = jdbc.queryForObject("SELECT count(*) FROM leave_requests WHERE manager_id = :managerId AND status = 'PENDING_MANAGER'", params, Long.class);
        result.put("pendingManagerApprovals", pending == null ? 0 : pending);

        Map<String, Object> attendance = jdbc.queryForMap("""
                SELECT
                  count(*) FILTER (WHERE ar.status = 'PRESENT') AS present,
                  count(*) FILTER (WHERE ar.status = 'OPEN') AS open,
                  count(*) FILTER (WHERE ar.status = 'INCOMPLETE') AS incomplete
                FROM attendance_records ar JOIN employees e ON e.id = ar.employee_id
                WHERE e.manager_id = :managerId AND e.status = 'ACTIVE' AND ar.work_date = :today
                """, params);
        Long onLeave = jdbc.queryForObject("""
                SELECT count(DISTINCT lr.employee_id) FROM leave_requests lr JOIN employees e ON e.id = lr.employee_id
                WHERE e.manager_id = :managerId AND e.status = 'ACTIVE' AND lr.status = 'APPROVED'
                  AND lr.start_date <= :today AND lr.end_date >= :today
                """, params, Long.class);
        long present = ((Number) attendance.get("present")).longValue();
        long open = ((Number) attendance.get("open")).longValue();
        long incomplete = ((Number) attendance.get("incomplete")).longValue();
        long leave = onLeave == null ? 0 : onLeave;
        long absent = Math.max(0, (headcount == null ? 0 : headcount) - present - open - incomplete - leave);
        result.put("todayAttendance", Map.of("present", present, "open", open, "incomplete", incomplete, "onLeave", leave, "absent", absent));

        Long absences = jdbc.queryForObject("""
                SELECT count(*) FROM absences a JOIN employees e ON e.id = a.employee_id
                WHERE e.manager_id = :managerId AND e.status = 'ACTIVE'
                  AND a.start_date <= :monthEnd AND a.end_date >= :monthStart
                """, params, Long.class);
        result.put("absencesThisMonth", absences == null ? 0 : absences);

        result.put("upcomingLeaves", jdbc.queryForList("""
                SELECT lr.id, e.first_name || ' ' || e.last_name AS employee_name, lr.start_date, lr.end_date, lr.status, lt.name AS leave_type
                FROM leave_requests lr JOIN employees e ON e.id = lr.employee_id JOIN leave_types lt ON lt.id = lr.leave_type_id
                WHERE e.manager_id = :managerId AND e.status = 'ACTIVE' AND lr.end_date >= :today
                  AND lr.status IN ('PENDING_MANAGER', 'PENDING_HR', 'APPROVED')
                ORDER BY lr.start_date LIMIT 8
                """, params));

        result.put("members", jdbc.queryForList("""
                SELECT e.id, e.first_name || ' ' || e.last_name AS full_name, d.name AS department, p.title AS position,
                       (SELECT ar.status FROM attendance_records ar WHERE ar.employee_id = e.id AND ar.work_date = :today) AS attendance_status,
                       EXISTS (SELECT 1 FROM leave_requests lr WHERE lr.employee_id = e.id AND lr.status = 'APPROVED'
                               AND lr.start_date <= :today AND lr.end_date >= :today) AS on_leave
                FROM employees e JOIN departments d ON d.id = e.department_id JOIN positions p ON p.id = e.position_id
                WHERE e.manager_id = :managerId AND e.status = 'ACTIVE'
                ORDER BY e.last_name, e.first_name
                """, params));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> hr() {
        LocalDate today = today();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("today", today)
                .addValue("monthStart", monthStart).addValue("monthEnd", monthEnd);
        Map<String, Object> result = new LinkedHashMap<>();

        Long active = jdbc.queryForObject("SELECT count(*) FROM employees WHERE status = 'ACTIVE'", params, Long.class);
        Long archived = jdbc.queryForObject("SELECT count(*) FROM employees WHERE status = 'ARCHIVED'", params, Long.class);
        long activeCount = active == null ? 0 : active;
        result.put("totalActiveEmployees", activeCount);
        result.put("totalArchivedEmployees", archived == null ? 0 : archived);

        result.put("employeesByDepartment", jdbc.queryForList("""
                SELECT d.name AS department, count(e.id) AS count
                FROM departments d LEFT JOIN employees e ON e.department_id = d.id AND e.status = 'ACTIVE'
                GROUP BY d.name ORDER BY d.name
                """, params));

        Long pendingHr = jdbc.queryForObject("SELECT count(*) FROM leave_requests WHERE status = 'PENDING_HR'", params, Long.class);
        Long pendingDocs = jdbc.queryForObject("SELECT count(*) FROM document_requests WHERE status = 'PENDING'", params, Long.class);
        result.put("pendingHrApprovals", pendingHr == null ? 0 : pendingHr);
        result.put("pendingDocuments", pendingDocs == null ? 0 : pendingDocs);
        result.put("leaveRequestsByStatus", jdbc.queryForList("SELECT status, count(*) AS count FROM leave_requests GROUP BY status ORDER BY status", params));
        result.put("documentsByStatus", jdbc.queryForList("SELECT status, count(*) AS count FROM document_requests GROUP BY status ORDER BY status", params));

        Map<String, Object> attendance = jdbc.queryForMap("""
                SELECT count(*) FILTER (WHERE status = 'PRESENT') AS present,
                       count(*) FILTER (WHERE status = 'OPEN') AS open,
                       count(*) FILTER (WHERE status = 'INCOMPLETE') AS incomplete
                FROM attendance_records WHERE work_date = :today
                """, params);
        Long onLeave = jdbc.queryForObject("""
                SELECT count(DISTINCT employee_id) FROM leave_requests WHERE status = 'APPROVED'
                  AND start_date <= :today AND end_date >= :today
                """, params, Long.class);
        long present = ((Number) attendance.get("present")).longValue();
        long open = ((Number) attendance.get("open")).longValue();
        long incomplete = ((Number) attendance.get("incomplete")).longValue();
        long leave = onLeave == null ? 0 : onLeave;
        long absent = Math.max(0, activeCount - present - open - incomplete - leave);
        result.put("todayAttendance", Map.of("present", present, "open", open, "incomplete", incomplete, "onLeave", leave, "absent", absent));

        Long unjustified = jdbc.queryForObject("""
                SELECT count(*) FROM absences WHERE type = 'UNJUSTIFIED' AND start_date <= :monthEnd AND end_date >= :monthStart
                """, params, Long.class);
        result.put("unjustifiedAbsencesThisMonth", unjustified == null ? 0 : unjustified);

        result.put("onLeaveToday", jdbc.queryForList("""
                SELECT e.id AS employee_id, e.first_name || ' ' || e.last_name AS employee_name, d.name AS department,
                       lr.start_date, lr.end_date, lt.name AS leave_type
                FROM leave_requests lr JOIN employees e ON e.id = lr.employee_id
                JOIN departments d ON d.id = e.department_id JOIN leave_types lt ON lt.id = lr.leave_type_id
                WHERE lr.status = 'APPROVED' AND lr.start_date <= :today AND lr.end_date >= :today
                ORDER BY e.last_name
                """, params));
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> global() {
        LocalDate today = today();
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate monthEnd = today.withDayOfMonth(today.lengthOfMonth());
        MapSqlParameterSource params = new MapSqlParameterSource().addValue("monthStart", monthStart).addValue("monthEnd", monthEnd);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalUsers", count("SELECT count(*) FROM users", params));
        result.put("usersByRole", jdbc.queryForList("""
                SELECT r.code AS role, count(u.id) AS count FROM roles r LEFT JOIN users u ON u.role_id = r.id
                GROUP BY r.code ORDER BY r.code
                """, params));
        result.put("totalActiveEmployees", count("SELECT count(*) FROM employees WHERE status = 'ACTIVE'", params));
        result.put("totalDepartments", count("SELECT count(*) FROM departments", params));
        result.put("totalPositions", count("SELECT count(*) FROM positions", params));
        result.put("leaveRequestsByStatus", jdbc.queryForList("SELECT status, count(*) AS count FROM leave_requests GROUP BY status ORDER BY status", params));
        result.put("documentsByStatus", jdbc.queryForList("SELECT status, count(*) AS count FROM document_requests GROUP BY status ORDER BY status", params));
        result.put("absencesThisMonth", count("SELECT count(*) FROM absences WHERE start_date <= :monthEnd AND end_date >= :monthStart", params));
        result.put("auditEventsTotal", count("SELECT count(*) FROM audit_logs", params));
        result.put("attendanceToday", jdbc.queryForList("SELECT status, count(*) AS count FROM attendance_records WHERE work_date = :today GROUP BY status", params.addValue("today", today)));
        return result;
    }

    private long count(String sql, MapSqlParameterSource params) {
        Long value = jdbc.queryForObject(sql, params, Long.class);
        return value == null ? 0 : value;
    }
}
