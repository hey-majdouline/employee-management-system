package com.ems.leave.repository;

import com.ems.leave.entity.LeaveRequestHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LeaveRequestHistoryRepository extends JpaRepository<LeaveRequestHistory, Long> {

    List<LeaveRequestHistory> findByLeaveRequestIdOrderByCreatedAtAscIdAsc(Long leaveRequestId);
}
