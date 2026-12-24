package com.ems.attendance.repository;

import com.ems.attendance.entity.Absence;
import com.ems.attendance.entity.AbsenceSource;
import com.ems.attendance.entity.AbsenceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface AbsenceRepository extends JpaRepository<Absence, Long> {

    List<Absence> findAllByOrderByStartDateDesc();

    List<Absence> findByEmployeeIdOrderByStartDateDesc(Long employeeId);

    List<Absence> findByEmployeeIdInOrderByStartDateDesc(Collection<Long> employeeIds);

    List<Absence> findByEmployeeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(Long employeeId, LocalDate endDate, LocalDate startDate);

    List<Absence> findByEmployeeIdInAndStartDateLessThanEqualAndEndDateGreaterThanEqual(Collection<Long> employeeIds, LocalDate endDate, LocalDate startDate);

    boolean existsByEmployeeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(Long employeeId, LocalDate endDate, LocalDate startDate);

    @Modifying
    @Query("delete from Absence a where a.employeeId = :employeeId and a.source = :source and a.type = :type and a.startDate <= :endDate and a.endDate >= :startDate")
    int deleteOverlapping(@Param("employeeId") Long employeeId, @Param("source") AbsenceSource source, @Param("type") AbsenceType type,
                          @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    long countByTypeAndStartDateLessThanEqualAndEndDateGreaterThanEqual(AbsenceType type, LocalDate endDate, LocalDate startDate);
}
