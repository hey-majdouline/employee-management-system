package com.ems.leave;

import com.ems.organization.entity.PublicHoliday;
import com.ems.organization.repository.PublicHolidayRepository;
import com.ems.settings.SettingsService;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Calcule les jours ouvrés (lundi-vendredi par défaut, hors jours fériés) — règle §6.2 du modèle de données.
 */
@Service
public class WorkingDayCalculator {

    private final SettingsService settingsService;
    private final PublicHolidayRepository holidayRepository;

    public WorkingDayCalculator(SettingsService settingsService, PublicHolidayRepository holidayRepository) {
        this.settingsService = settingsService;
        this.holidayRepository = holidayRepository;
    }

    public Set<LocalDate> holidaysBetween(LocalDate start, LocalDate end) {
        Set<LocalDate> holidays = new HashSet<>();
        for (PublicHoliday holiday : holidayRepository.findByHolidayDateBetweenOrderByHolidayDateAsc(start, end)) {
            holidays.add(holiday.getHolidayDate());
        }
        return holidays;
    }

    public boolean isWorkingDay(LocalDate date) {
        Set<DayOfWeek> workingDays = settingsService.getWorkingDays();
        return workingDays.contains(date.getDayOfWeek()) && !holidayRepository.existsByHolidayDate(date);
    }

    public int countWorkingDays(LocalDate start, LocalDate end) {
        if (end.isBefore(start)) {
            return 0;
        }
        Set<DayOfWeek> workingDays = settingsService.getWorkingDays();
        Set<LocalDate> holidays = holidaysBetween(start, end);
        int count = 0;
        LocalDate current = start;
        while (!current.isAfter(end)) {
            if (workingDays.contains(current.getDayOfWeek()) && !holidays.contains(current)) {
                count++;
            }
            current = current.plusDays(1);
        }
        return count;
    }
}
