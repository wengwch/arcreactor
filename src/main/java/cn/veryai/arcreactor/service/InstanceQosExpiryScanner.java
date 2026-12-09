package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.repo.InstanceQosRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Scans current QoS targets and dispatches resets after their deadlines. */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceQosExpiryScanner {
    private static final int PAGE_SIZE = 200;
    private static final int MAX_PAGES_PER_TICK = 50;

    private final InstanceQosRepo repository;
    private final InstanceQosService instanceQosService;
    private volatile boolean ready;
    private String cursor;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        ready = true;
    }

    @Scheduled(fixedDelayString = "${instance.qos.scan-interval:1m}")
    @SchedulerLock(name = "InstanceQosExpiryScanner.scan", lockAtLeastFor = "${instance.qos.scan-interval:1m}")
    public void scan() {
        LockAssert.assertLocked();
        if (!ready) return;
        try {
            for (int page = 0; page < MAX_PAGES_PER_TICK; page++) {
                var entries = repository.findTrackedInstanceIds(cursor, PAGE_SIZE);
                for (String instanceId : entries) {
                    expire(instanceId);
                }
                if (entries.size() < PAGE_SIZE) {
                    cursor = null;
                    return;
                }
                cursor = entries.getLast();
            }
            // Continue from this cursor next tick so large instance sets cannot starve later rows.
        } catch (RuntimeException error) {
            log.warn("QoS expiry scan failed; the next tick will retry", error);
        }
    }

    private void expire(String instanceId) {
        try {
            instanceQosService.expire(instanceId).whenComplete((result, error) -> {
                if (error != null) log.warn("QoS expiry failed: instanceId={}", instanceId, error);
            });
        } catch (RuntimeException error) {
            log.warn("QoS expiry failed: instanceId={}", instanceId, error);
        }
    }
}
