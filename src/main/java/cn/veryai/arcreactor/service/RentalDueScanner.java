package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.lease.command.ReconcileLease;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Checks lease period deadlines; pending workflows use actor recovery and internal timers. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RentalDueScanner {
    private final PekkoRuntime runtime;
    private final RentalViewRepo repository;
    private volatile boolean ready;
    private Instant startTime;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        ready = true;
    }

    @Scheduled(fixedDelayString = "${rental.scan-interval:1m}")
    @SchedulerLock(name = "RentalDueScanner.scan", lockAtLeastFor = "${rental.scan-interval:1m}")
    public void scan() {
        LockAssert.assertLocked();
        if (!ready || !runtime.getConfig().isProjectionEnabled()) return;
        try {
            Instant endTime = Instant.now();
            if (startTime == null) startTime = endTime.minus(1, ChronoUnit.DAYS);
            for (String leaseId : repository.findDueLeases(startTime, endTime)) {
                runtime.leaseActor(leaseId).tell(new ReconcileLease());
            }
            // Advance only after dispatching the whole window, with overlap for short projection delays.
            startTime = endTime.minusSeconds(5);
        } catch (RuntimeException error) {
            log.warn("Rental due scan failed; the next tick will retry", error);
        }
    }
}
