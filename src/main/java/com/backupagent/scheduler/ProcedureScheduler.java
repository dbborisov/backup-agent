package com.backupagent.scheduler;

import com.backupagent.domain.ProcedureEntity;
import com.backupagent.domain.RunStatus;
import com.backupagent.domain.RunTrigger;
import com.backupagent.engine.ProcedureExecutionService;
import com.backupagent.repository.ProcedureRepository;
import com.backupagent.repository.RunRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Schedules enabled procedures that have a cron expression.
 * Uses Spring's TaskScheduler + CronTrigger.
 */
@Service
public class ProcedureScheduler {

    private static final Logger log = LoggerFactory.getLogger(ProcedureScheduler.class);

    private final TaskScheduler taskScheduler;
    private final ProcedureRepository procedureRepository;
    private final RunRepository runRepository;
    private final ProcedureExecutionService procedureExecutionService;

    private final Map<Long, ScheduledFuture<?>> scheduled = new ConcurrentHashMap<>();

    public ProcedureScheduler(TaskScheduler taskScheduler,
                              ProcedureRepository procedureRepository,
                              RunRepository runRepository,
                              ProcedureExecutionService procedureExecutionService) {
        this.taskScheduler = taskScheduler;
        this.procedureRepository = procedureRepository;
        this.runRepository = runRepository;
        this.procedureExecutionService = procedureExecutionService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        rescheduleAll();
    }

    public void rescheduleAll() {
        // cancel old
        scheduled.values().forEach(f -> {
            try { f.cancel(false); } catch (Exception ignored) {}
        });
        scheduled.clear();

        for (ProcedureEntity p : procedureRepository.findAllByEnabledTrue()) {
            scheduleIfNeeded(p);
        }
        log.info("Scheduler loaded {} enabled procedures", scheduled.size());
    }

    public void reschedule(Long procedureId) {
        try {
            ScheduledFuture<?> f = scheduled.remove(procedureId);
            if (f != null) {
                f.cancel(false);
            }
        } catch (Exception ignored) {}

        procedureRepository.findById(procedureId).ifPresent(this::scheduleIfNeeded);
    }

    public Optional<ZonedDateTime> computeNextRun(ProcedureEntity p) {
        String cron = normalizeCron(p.getCronExpression());
        if (cron == null) return Optional.empty();
        try {
            ZoneId zone = ZoneId.of(Optional.ofNullable(p.getTimeZone()).orElse("Europe/Sofia"));
            CronExpression expr = CronExpression.parse(cron);
            ZonedDateTime next = expr.next(ZonedDateTime.now(zone));
            return Optional.ofNullable(next);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private void scheduleIfNeeded(ProcedureEntity p) {
        if (p == null || !p.isEnabled()) return;
        String cron = normalizeCron(p.getCronExpression());
        if (cron == null) return;

        ZoneId zone = ZoneId.of(Optional.ofNullable(p.getTimeZone()).orElse("Europe/Sofia"));
        CronTrigger trigger = new CronTrigger(cron, zone);

        ScheduledFuture<?> future = taskScheduler.schedule(() -> {
            try {
                // prevent overlapping runs
                if (runRepository.existsByProcedureIdAndStatus(p.getId(), RunStatus.RUNNING)) {
                    log.warn("Skip cron run for procedure {} because a run is already RUNNING", p.getName());
                    return;
                }
                procedureExecutionService.runNow(p.getId(), RunTrigger.CRON);
            } catch (Exception e) {
                log.error("Cron run failed for procedure {}: {}", p.getName(), e.getMessage(), e);
            }
        }, trigger);

        if (future != null) {
            scheduled.put(p.getId(), future);
            log.info("Scheduled procedure '{}' with cron '{}' tz={}", p.getName(), cron, zone);
        } else {
            log.warn("TaskScheduler returned null ScheduledFuture for procedure '{}'", p.getName());
        }
    }

    /**
     * Accept 5-field crons (min hour dom mon dow) by prefixing seconds.
     */
    private String normalizeCron(String raw) {
        try {
            return CronUtils.normalizeAndValidate(raw);
        } catch (Exception e) {
            log.warn("Invalid cron '{}' for procedure - not scheduled: {}", raw, e.getMessage());
            return null;
        }
    }
}
