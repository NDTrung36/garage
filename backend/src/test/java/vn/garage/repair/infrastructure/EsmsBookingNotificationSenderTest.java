package vn.garage.repair.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.garage.repair.application.BookingNotificationSender.Outcome;
import vn.garage.repair.domain.BookingNotificationChannel;
import vn.garage.repair.domain.BookingNotificationStore.Notification;

class EsmsBookingNotificationSenderTest {
    private static final String SMS_ENDPOINT = "https://rest.esms.vn/MainService.svc/json/SendMultipleMessage_V4_post_json/";
    private static final String ZALO_ENDPOINT = "https://rest.esms.vn/MainService.svc/json/SendZaloMessage_V6/";

    @Test
    void sendsApprovedSmsTemplateWithVietnamesePhoneAndStableRequestId() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        UUID requestId = UUID.fromString("8cb8dd90-04f3-4f45-80cd-84e4335ef002");
        server.expect(requestTo(SMS_ENDPOINT)).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.Phone").value("0912345678"))
                .andExpect(jsonPath("$.SmsType").value("2"))
                .andExpect(jsonPath("$.RequestId").value(requestId.toString()))
                .andExpect(jsonPath("$.Content").value("Garage Garage Test: BK-23456789ABCD 06/01/2031 16:00"))
                .andRespond(withSuccess("{\"CodeResult\":\"100\",\"SMSID\":\"esms-123\"}", MediaType.APPLICATION_JSON));
        var sender = new EsmsBookingNotificationSender(configuration(true, false), builder);

        var result = sender.send(notification(requestId, BookingNotificationChannel.SMS));

        assertEquals(Outcome.ACCEPTED, result.outcome());
        assertEquals("esms-123", result.providerMessageId());
        server.verify();
    }

    @Test
    void sendsZaloUsingTheApprovedTemplateDataAndSandbox() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        UUID requestId = UUID.fromString("8cb8dd90-04f3-4f45-80cd-84e4335ef003");
        server.expect(requestTo(ZALO_ENDPOINT)).andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.Phone").value("0912345678"))
                .andExpect(jsonPath("$.OAID").value("oa-1"))
                .andExpect(jsonPath("$.TempID").value("template-1"))
                .andExpect(jsonPath("$.TempData.booking_code").value("BK-23456789ABCD"))
                .andExpect(jsonPath("$.TempData.appointment_time").value("06/01/2031 16:00"))
                .andExpect(jsonPath("$.Sandbox").value("1"))
                .andRespond(withSuccess("{\"CodeResult\":\"100\",\"SMSID\":\"zalo-123\"}", MediaType.APPLICATION_JSON));
        var sender = new EsmsBookingNotificationSender(configuration(false, true), builder);

        var result = sender.send(notification(requestId, BookingNotificationChannel.ZALO));

        assertEquals(Outcome.ACCEPTED, result.outcome());
        server.verify();
    }

    @Test
    void treatsDuplicateProviderRequestIdAsUnknownForReconciliation() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SMS_ENDPOINT)).andRespond(withSuccess(
                "{\"CodeResult\":\"124\",\"ErrorMessage\":\"duplicate\"}", MediaType.APPLICATION_JSON));
        var sender = new EsmsBookingNotificationSender(configuration(true, false), builder);

        var result = sender.send(notification(UUID.randomUUID(), BookingNotificationChannel.SMS));

        assertEquals(Outcome.UNKNOWN, result.outcome());
        assertEquals("124", result.resultCode());
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"CodeResult\":\"100\"}",
            "{\"CodeResult\":\"100\",\"SMSID\":\"\"}",
            "{\"CodeResult\":\"100\",\"SMSID\":\"invalid id\"}"
    })
    void reconcilesSuccessWithoutUsableMessageId(String response) {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SMS_ENDPOINT)).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
        var sender = new EsmsBookingNotificationSender(configuration(true, false), builder);

        var result = sender.send(notification(UUID.randomUUID(), BookingNotificationChannel.SMS));

        assertEquals(Outcome.UNKNOWN, result.outcome());
        assertEquals("100", result.resultCode());
        assertNull(result.providerMessageId());
        server.verify();
    }

    private static BookingNotificationConfiguration configuration(boolean sms, boolean zalo) {
        var environment = new MockEnvironment()
                .withProperty("garage.notifications.esms.api-key", "api-test")
                .withProperty("garage.notifications.esms.secret-key", "secret-test")
                .withProperty("garage.notifications.esms.sandbox", "true")
                .withProperty("garage.notifications.garage-name", "Garage Test")
                .withProperty("garage.notifications.sms.enabled", Boolean.toString(sms))
                .withProperty("garage.notifications.sms.brandname", "GARAGETEST")
                .withProperty("garage.notifications.sms.content", "Garage {garageName}: {bookingCode} {appointmentTime}")
                .withProperty("garage.notifications.zalo.enabled", Boolean.toString(zalo))
                .withProperty("garage.notifications.zalo.oaid", "oa-1")
                .withProperty("garage.notifications.zalo.template-id", "template-1");
        return new BookingNotificationConfiguration(environment);
    }

    private static Notification notification(UUID requestId, BookingNotificationChannel channel) {
        return new Notification(7, requestId, channel, 1, UUID.randomUUID(), "BK-23456789ABCD",
                "+84912345678", OffsetDateTime.parse("2031-01-06T09:00:00Z"),
                OffsetDateTime.parse("2031-01-06T09:15:00Z"));
    }
}
