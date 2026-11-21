package vn.garage.repair.infrastructure;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import vn.garage.repair.domain.BookingNotificationChannel;

@Component
public class BookingNotificationConfiguration {
    private static final Logger LOGGER = LoggerFactory.getLogger(BookingNotificationConfiguration.class);
    private final Environment environment;

    public BookingNotificationConfiguration(Environment environment) {
        this.environment = environment;
        var sms = sms();
        var zalo = zalo();
        if (sms.enabled() && !sms.available()) {
            LOGGER.warn("SMS notifications are enabled but required eSMS settings are incomplete.");
        }
        if (zalo.enabled() && !zalo.available()) {
            LOGGER.warn("Zalo notifications are enabled but required eSMS settings are incomplete.");
        }
    }

    public List<BookingNotificationChannel> availableChannels() {
        var channels = new ArrayList<BookingNotificationChannel>();
        if (sms().available()) channels.add(BookingNotificationChannel.SMS);
        if (zalo().available()) channels.add(BookingNotificationChannel.ZALO);
        return List.copyOf(channels);
    }

    public ChannelSettings sms() {
        return new ChannelSettings(enabled("garage.notifications.sms.enabled"),
                value("garage.notifications.esms.api-key"), value("garage.notifications.esms.secret-key"),
                value("garage.notifications.sms.brandname"), value("garage.notifications.sms.content"),
                null, null, value("garage.notifications.garage-name"), sandbox());
    }

    public ChannelSettings zalo() {
        return new ChannelSettings(enabled("garage.notifications.zalo.enabled"),
                value("garage.notifications.esms.api-key"), value("garage.notifications.esms.secret-key"),
                null, null, value("garage.notifications.zalo.oaid"),
                value("garage.notifications.zalo.template-id"), value("garage.notifications.garage-name"), sandbox());
    }

    private boolean sandbox() {
        return enabled("garage.notifications.esms.sandbox");
    }

    private boolean enabled(String key) {
        return Boolean.parseBoolean(value(key));
    }

    private String value(String key) {
        return environment.getProperty(key, "").trim();
    }

    public record ChannelSettings(boolean enabled, String apiKey, String secretKey, String brandname,
                                  String smsContent, String oaId, String templateId, String garageName,
                                  boolean sandbox) {
        public boolean available() {
            if (!enabled || apiKey.isBlank() || secretKey.isBlank()) return false;
            boolean smsConfigured = brandname != null && !brandname.isBlank() && smsContent != null
                    && smsContent.contains("{garageName}") && smsContent.contains("{bookingCode}")
                    && smsContent.contains("{appointmentTime}") && !garageName.isBlank();
            boolean zaloConfigured = oaId != null && !oaId.isBlank() && templateId != null
                    && !templateId.isBlank();
            return smsConfigured || zaloConfigured;
        }
    }
}
