package com.ems.leave.repository;

import com.ems.leave.entity.LeaveRequest;
import com.ems.leave.entity.LeaveStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long>, JpaSpecificationExecutor<LeaveRequest> {

    List<LeaveRequest> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);

    List<LeaveRequest> findByManagerIdOrderByCreatedAtAsc(Long managerId);

    List<LeaveRequest> findByEmployeeIdAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long employeeId, Collection<LeaveStatus> statuses, LocalDate endDate, LocalDate startDate);

    List<LeaveRequest> findByEmployeeIdAndStatusAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Long employeeId, LeaveStatus status, LocalDate endDate, LocalDate startDate);

    long countByStatus(LeaveStatus status);

    long countByEmployeeIdAndStatus(Long employeeId, LeaveStatus status);

    long countByManagerIdAndStatus(Long managerId, LeaveStatus status);

    List<LeaveRequest> findByEmployeeIdAndManagerIdAndStatus(Long employeeId, Long managerId, LeaveStatus status);

    List<LeaveRequest> findByEmployeeIdInAndStatusInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            Collection<Long> employeeIds, Collection<LeaveStatus> statuses, LocalDate endDate, LocalDate startDate);
}
