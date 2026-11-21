SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;

CREATE TABLE dbo.booking_notifications (
    booking_id BIGINT NOT NULL CONSTRAINT PK_booking_notifications PRIMARY KEY,
    request_id UNIQUEIDENTIFIER NOT NULL,
    channel VARCHAR(4) NOT NULL,
    booking_version BIGINT NOT NULL,
    status VARCHAR(12) NOT NULL CONSTRAINT DF_booking_notifications_status DEFAULT ('PENDING'),
    attempt_count TINYINT NOT NULL CONSTRAINT DF_booking_notifications_attempt_count DEFAULT (0),
    slot_starts_at DATETIMEOFFSET(3) NOT NULL,
    next_attempt_at DATETIMEOFFSET(3) NOT NULL,
    expires_at DATETIMEOFFSET(3) NOT NULL,
    lease_until DATETIMEOFFSET(3) NULL,
    lease_token UNIQUEIDENTIFIER NULL,
    provider_message_id VARCHAR(100) NULL,
    result_code VARCHAR(40) NULL,
    created_at DATETIMEOFFSET(3) NOT NULL CONSTRAINT DF_booking_notifications_created_at
        DEFAULT (TODATETIMEOFFSET(SYSUTCDATETIME(), '+00:00')),
    updated_at DATETIMEOFFSET(3) NOT NULL CONSTRAINT DF_booking_notifications_updated_at
        DEFAULT (TODATETIMEOFFSET(SYSUTCDATETIME(), '+00:00')),
    CONSTRAINT FK_booking_notifications_booking FOREIGN KEY (booking_id) REFERENCES dbo.bookings(id),
    CONSTRAINT UX_booking_notifications_request_id UNIQUE (request_id),
    CONSTRAINT CK_booking_notifications_channel CHECK (channel IN ('SMS', 'ZALO')),
    CONSTRAINT CK_booking_notifications_status CHECK
        (status IN ('PENDING', 'PROCESSING', 'RETRY', 'ACCEPTED', 'FAILED', 'UNKNOWN', 'SKIPPED')),
    CONSTRAINT CK_booking_notifications_attempt_count CHECK (attempt_count BETWEEN 0 AND 3),
    CONSTRAINT CK_booking_notifications_booking_version CHECK (booking_version >= 0),
    CONSTRAINT CK_booking_notifications_expiry CHECK (expires_at > created_at),
    CONSTRAINT CK_booking_notifications_lease CHECK
        ((status = 'PROCESSING' AND lease_until IS NOT NULL AND lease_token IS NOT NULL)
         OR (status <> 'PROCESSING' AND lease_until IS NULL AND lease_token IS NULL))
);

CREATE INDEX IX_booking_notifications_due
    ON dbo.booking_notifications (status, next_attempt_at, booking_id);
CREATE INDEX IX_booking_notifications_expired_leases
    ON dbo.booking_notifications (status, lease_until, booking_id);
