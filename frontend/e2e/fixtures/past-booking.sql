-- Run once after Flyway on the disposable browser test database.
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;

IF DB_NAME() NOT LIKE 'garage[_]migration[_]test[_]%' AND DB_NAME() <> 'garage_migration_test'
    THROW 50000, 'Expected a dedicated Garage test database.', 1;

SET XACT_ABORT ON;
BEGIN TRANSACTION;
DECLARE @customer BIGINT, @vehicle BIGINT, @slot BIGINT;

INSERT dbo.customers(full_name,phone_normalized) VALUES(N'Khach E2E','+84910000999');
SET @customer=SCOPE_IDENTITY();

INSERT dbo.vehicles(customer_id,vehicle_type,plate_display,plate_normalized)
VALUES(@customer,'CAR','E2ENOSHOW','E2ENOSHOW');
SET @vehicle=SCOPE_IDENTITY();

INSERT dbo.appointment_slots(starts_at,ends_at,vehicle_type,capacity,closed)
VALUES('2020-02-01T08:00:00+07:00','2020-02-01T09:00:00+07:00','CAR',1,0);
SET @slot=SCOPE_IDENTITY();

INSERT dbo.bookings(code,customer_id,vehicle_id,slot_id,source,status,vehicle_type_snapshot,
                    contact_name_snapshot,contact_phone_snapshot,plate_snapshot,plate_normalized_snapshot)
VALUES('BK-NOSHOWE2ETEST',@customer,@vehicle,@slot,'ONLINE','CONFIRMED','CAR',N'Khach E2E',
       '+84910000999','E2ENOSHOW','E2ENOSHOW');
COMMIT TRANSACTION;
