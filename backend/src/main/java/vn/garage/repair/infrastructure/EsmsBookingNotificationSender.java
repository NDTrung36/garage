package vn.garage.repair.infrastructure;

import java.time.format.DateTimeFormatter;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.garage.repair.application.BookingNotificationSender;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.BookingNotificationStore.Notification;

@Component
public class EsmsBookingNotificationSender implements BookingNotificationSender {
    private static final String SMS_ENDPOINT = "https://rest.esms.vn/MainService.svc/json/SendMultipleMessage_V4_post_json/";
    private static final String ZALO_ENDPOINT = "https://rest.esms.vn/MainService.svc/json/SendZaloMessage_V6/";
    private static final DateTimeFormatter GARAGE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final BookingNotificationConfiguration configuration;
    private final RestClient client;

    public EsmsBookingNotificationSender(BookingNotificationConfiguration configuration,
                                         @Qualifier("bookingNotificationRestClientBuilder") RestClient.Builder builder) {
        this.configuration = configuration;
        this.client = builder.build();
    }

    @Override
    public SendResult send(Notification notification) {
        var settings = notification.channel() == BookingNotificationChannel.SMS
                ? configuration.sms() : configuration.zalo();
        if (!settings.available()) return new SendResult(Outcome.FAILED, "CHANNEL_DISABLED", null);
        Map<String, Object> request = notification.channel() == BookingNotificationChannel.SMS
                ? smsRequest(notification, settings) : zaloRequest(notification, settings);
        try {
            ProviderResponse response = client.post()
                    .uri(notification.channel() == BookingNotificationChannel.SMS ? SMS_ENDPOINT : ZALO_ENDPOINT)
                    .body(request).retrieve().body(ProviderResponse.class);
            if (response == null || response.codeResult() == null) {
                return new SendResult(Outcome.RETRY, "INVALID_PROVIDER_RESPONSE", null);
            }
            if (response.codeResult().equals("100")) {
                String id = response.smsId();
                if (id == null || !id.matches("[A-Za-z0-9_-]{1,100}")) {
                    return new SendResult(Outcome.UNKNOWN, "100", null);
                }
                return new SendResult(Outcome.ACCEPTED, "100", id);
            }
            if (response.codeResult().equals("124")) {
                return new SendResult(Outcome.UNKNOWN, "124", null);
            }
            return new SendResult(Outcome.FAILED, safeCode(response.codeResult()), null);
        } catch (HttpStatusCodeException failure) {
            int status = failure.getStatusCode().value();
            if (status == 429 || status >= 500) return new SendResult(Outcome.RETRY, "HTTP_" + status, null);
            return new SendResult(Outcome.FAILED, "HTTP_" + status, null);
        } catch (RestClientException failure) {
            return new SendResult(Outcome.RETRY, "PROVIDER_UNAVAILABLE", null);
        }
    }

    private static Map<String, Object> smsRequest(Notification notification,
                                                   BookingNotificationConfiguration.ChannelSettings settings) {
        var body = new LinkedHashMap<String, Object>();
        body.put("ApiKey", settings.apiKey());
        body.put("SecretKey", settings.secretKey());
        body.put("Phone", nationalPhone(notification.phone()));
        body.put("Brandname", settings.brandname());
        body.put("Content", settings.smsContent().replace("{garageName}", settings.garageName())
                .replace("{bookingCode}", notification.bookingCode())
                .replace("{appointmentTime}", garageTime(notification.slotStartsAt())));
        body.put("SmsType", "2");
        body.put("IsUnicode", "1");
        body.put("RequestId", notification.requestId().toString());
        body.put("Sandbox", settings.sandbox() ? "1" : "0");
        return body;
    }

    private static Map<String, Object> zaloRequest(Notification notification,
                                                   BookingNotificationConfiguration.ChannelSettings settings) {
        var tempData = new LinkedHashMap<String, String>();
        tempData.put("booking_code", notification.bookingCode());
        tempData.put("appointment_time", garageTime(notification.slotStartsAt()));
        var body = new LinkedHashMap<String, Object>();
        body.put("ApiKey", settings.apiKey());
        body.put("SecretKey", settings.secretKey());
        body.put("OAID", settings.oaId());
        body.put("Phone", nationalPhone(notification.phone()));
        body.put("TempData", tempData);
        body.put("TempID", settings.templateId());
        body.put("campaignid", "Xac nhan dat lich sua xe");
        body.put("RequestId", notification.requestId().toString());
        body.put("Sandbox", settings.sandbox() ? "1" : "0");
        body.put("SendingMode", "1");
        return body;
    }

    private static String nationalPhone(String phone) {
        return phone.startsWith("+84") ? "0" + phone.substring(3) : phone;
    }

    private static String garageTime(java.time.OffsetDateTime value) {
        return GARAGE_TIME.format(value.atZoneSameInstant(ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    private static String safeCode(String code) {
        return code.matches("[0-9]{3}") ? code : "PROVIDER_REJECTED";
    }

    private record ProviderResponse(@com.fasterxml.jackson.annotation.JsonProperty("CodeResult") String codeResult,
                                    @com.fasterxml.jackson.annotation.JsonProperty("SMSID") String smsId) { }
}
