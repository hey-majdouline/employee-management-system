package com.ems.attendance;

import com.ems.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Job quotidien : clôture des pointages ouverts et détection des absences injustifiées.
 */
@Component
public class AttendanceJobs {

    private static final Logger log = LoggerFactory.getLogger(AttendanceJobs.class);

    private final AttendanceService attendanceService;
    private final AppProperties props;

    public AttendanceJobs(AttendanceService attendanceService, AppProperties props) {
        this.attendanceService = attendanceService;
        this.props = props;
    }

    @Scheduled(cron = "${app.jobs.day-close-cron}", zone = "${app.timezone}")
    public void dayClose() {
        if (!props.jobs().enabled()) {
            return;
        }
        log.info("Démarrage du job de clôture de journée");
        try {
            attendanceService.runDayClose();
            log.info("Job de clôture de journée terminé");
        } catch (Exception ex) {
            log.error("Échec du job de clôture de journée", ex);
        }
    }
}
