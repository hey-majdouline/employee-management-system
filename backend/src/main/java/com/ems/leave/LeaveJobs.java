package com.ems.leave;

import com.ems.config.AppProperties;
import com.ems.employee.entity.EmployeeStatus;
import com.ems.employee.repository.EmployeeRepository;
import com.ems.settings.SettingsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Job annuel : initialise les soldes de congés de la nouvelle année pour les employés actifs
 * (droit annuel par défaut des types de congés, report à 0 — règle V1).
 */
@Component
public class LeaveJobs {

    private static final Logger log = LoggerFactory.getLogger(LeaveJobs.class);

    private final EmployeeRepository employeeRepository;
    private final LeaveService leaveService;
    private final SettingsService settingsService;
    private final AppProperties props;

    public LeaveJobs(EmployeeRepository employeeRepository, LeaveService leaveService, SettingsService settingsService, AppProperties props) {
        this.employeeRepository = employeeRepository;
        this.leaveService = leaveService;
        this.settingsService = settingsService;
        this.props = props;
    }

    @Scheduled(cron = "${app.jobs.year-rollover-cron}", zone = "${app.timezone}")
    @Transactional
    public void yearRollover() {
        if (!props.jobs().enabled()) {
            return;
        }
        int year = LocalDate.now(settingsService.zone()).getYear();
        long count = 0;
        for (var employee : employeeRepository.findByStatus(EmployeeStatus.ACTIVE)) {
            leaveService.initializeBalances(employee.getId(), year);
            count++;
        }
        log.info("Job annuel de soldes de congés : {} employé(s) traité(s) pour {}", count, year);
    }
}
