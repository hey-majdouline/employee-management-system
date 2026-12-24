package com.ems.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "attendance_corrections")
@Getter
@Setter
@NoArgsConstructor
public class AttendanceCorrection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attendance_id", nullable = false)
    private Long attendanceId;

    @Column(name = "corrected_by", nullable = false)
    private Long correctedBy;

    @Column(name = "old_check_in_at")
    private Instant oldCheckInAt;

    @Column(name = "old_check_out_at")
    private Instant oldCheckOutAt;

    @Column(name = "new_check_in_at")
    private Instant newCheckInAt;

    @Column(name = "new_check_out_at")
    private Instant newCheckOutAt;

    @Column(name = "old_status", length = 20)
    private String oldStatus;

    @Column(name = "new_status", length = 20)
    private String newStatus;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();
}
