package com.ems.leave.repository;

import com.ems.leave.entity.LeaveBalance;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {

    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeIdAndYear(Long employeeId, Long leaveTypeId, Integer year);

    List<LeaveBalance> findByEmployeeIdAndYearOrderByLeaveTypeIdAsc(Long employeeId, Integer year);

    List<LeaveBalance> findByEmployeeIdInAndYearOrderByEmployeeIdAscLeaveTypeIdAsc(List<Long> employeeIds, Integer year);

    List<LeaveBalance> findByYearOrderByEmployeeIdAscLeaveTypeIdAsc(Integer year);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from LeaveBalance b where b.employeeId = :employeeId and b.leaveTypeId = :leaveTypeId and b.year = :year")
    Optional<LeaveBalance> findForUpdate(@Param("employeeId") Long employeeId, @Param("leaveTypeId") Long leaveTypeId, @Param("year") Integer year);

    boolean existsByLeaveTypeId(Long leaveTypeId);
}
