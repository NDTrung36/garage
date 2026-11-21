package vn.garage.repair.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.garage.repair.application.BookingNotificationDispatcher;

@Component
public class BookingNotificationJob {
    private static final Logger LOGGER = LoggerFactory.getLogger(BookingNotificationJob.class);
    private final BookingNotificationDispatcher dispatcher;

    public BookingNotificationJob(BookingNotificationDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = 5_000)
    public void dispatch() {
        try {
            dispatcher.dispatchBatch();
        } catch (RuntimeException failure) {
            LOGGER.warn("Booking notification dispatch failed. Check database and provider configuration.");
        }
    }
}
