package vn.garage.repair.application;

import vn.garage.repair.domain.BookingNotificationStore.Notification;

public interface BookingNotificationSender {
    SendResult send(Notification notification);

    enum Outcome { ACCEPTED, RETRY, FAILED, UNKNOWN }

    record SendResult(Outcome outcome, String resultCode, String providerMessageId) { }
}
