package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import cn.veryai.arcreactor.actor.lease.command.ReconcileLease;
import cn.veryai.arcreactor.entity.LeaseDueEntry;
import cn.veryai.arcreactor.repo.RentalViewRepo;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Checks persisted lease deadlines; order polling belongs to the actors themselves. */
@Slf4j
@Component
@RequiredArgsConstructor
public class RentalDueScanner {
    private static final int PAGE_SIZE = 200;
    private static final int MAX_PAGES_PER_TICK = 50;

    private final PekkoRuntime runtime;
    private final RentalViewRepo repository;
    private volatile boolean ready;
    private Instant cutoff;
    private LeaseDueEntry cursor;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        ready = true;
    }

    @Scheduled(fixedDelayString = "${rental.scan-interval:30s}")
    public void scan() {
        if (!ready || !runtime.getConfig().isProjectionEnabled()) return;
        try {
            if (cutoff == null) cutoff = Instant.now();
            for (int page = 0; page < MAX_PAGES_PER_TICK; page++) {
                var entries = repository.findDueLeases(cutoff, cursor, PAGE_SIZE);
                for (LeaseDueEntry entry : entries) {
                    runtime.leaseActor(entry.leaseId()).tell(new ReconcileLease());
                }
                if (entries.size() < PAGE_SIZE) {
                    cursor = null;
                    cutoff = null;
                    return;
                }
                cursor = entries.getLast();
            }
            // Keep this scan's cursor across ticks so repeatedly due first pages cannot starve later rows.
        } catch (RuntimeException error) {
            log.warn("Rental due scan failed; the next tick will retry", error);
        }
    }
}
