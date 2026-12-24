package com.ems.attendance.repository;

import com.ems.attendance.entity.AttendanceCorrection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AttendanceCorrectionRepository extends JpaRepository<AttendanceCorrection, Long> {

    List<AttendanceCorrection> findByAttendanceIdOrderByCreatedAtDescIdDesc(Long attendanceId);
}
