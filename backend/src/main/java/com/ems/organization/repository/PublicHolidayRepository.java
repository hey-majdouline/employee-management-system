package com.ems.organization.repository;

import com.ems.organization.entity.PublicHoliday;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PublicHolidayRepository extends JpaRepository<PublicHoliday, Long> {

    List<PublicHoliday> findByHolidayDateBetweenOrderByHolidayDateAsc(LocalDate start, LocalDate end);

    List<PublicHoliday> findAllByOrderByHolidayDateAsc();

    Optional<PublicHoliday> findByHolidayDate(LocalDate date);

    boolean existsByHolidayDate(LocalDate date);
}
