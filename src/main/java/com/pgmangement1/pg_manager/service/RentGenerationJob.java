package com.pgmangement1.pg_manager.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Creates the monthly rent records in the background instead of on every page load: once when the app
 * starts and then every 15 minutes. It only ever creates missing records (RentService never changes
 * existing ones), and RentService.generateDues is synchronized, so a run can neither duplicate rent nor
 * overlap with another run. fixedDelay means the next run starts 15 minutes after the previous one ended.
 */
@Component
public class RentGenerationJob {

    private static final Logger log = LoggerFactory.getLogger(RentGenerationJob.class);
    static final long INTERVAL_MS = 15 * 60 * 1000L;

    private final RentService rentService;

    public RentGenerationJob(RentService rentService) {
        this.rentService = rentService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        run();
    }

    @Scheduled(fixedDelay = INTERVAL_MS, initialDelay = INTERVAL_MS)
    public void everyFifteenMinutes() {
        run();
    }

    void run() {
        try {
            rentService.generateDues();
        } catch (Exception e) {
            // never let one failed run stop the schedule; the next run tries again
            log.error("Scheduled rent generation failed", e);
        }
    }
}
