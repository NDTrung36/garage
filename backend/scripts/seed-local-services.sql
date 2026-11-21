SET NOCOUNT ON;
SET XACT_ABORT ON;

BEGIN TRANSACTION;

-- Seed development-only catalog entries by code, leaving existing Admin data intact.
DECLARE @seed TABLE (
    code VARCHAR(40) NOT NULL,
    name NVARCHAR(150) NOT NULL,
    description NVARCHAR(1000) NOT NULL,
    vehicle_type VARCHAR(10) NOT NULL,
    reference_price DECIMAL(18,0) NOT NULL
);

INSERT INTO @seed (code, name, description, vehicle_type, reference_price)
VALUES
    ('DEMO-INSPECTION-CAR', N'Kiểm tra tổng quát ô tô', N'Dịch vụ mẫu để kiểm thử đặt lịch local.', 'CAR', 150000),
    ('DEMO-INSPECTION-MOTORBIKE', N'Kiểm tra tổng quát xe máy', N'Dịch vụ mẫu để kiểm thử đặt lịch local.', 'MOTORBIKE', 50000),
    ('DEMO-CAR-OIL', N'Thay dầu động cơ ô tô', N'Thay dầu động cơ theo khuyến nghị.', 'CAR', 450000),
    ('DEMO-CAR-BRAKE', N'Kiểm tra hệ thống phanh ô tô', N'Kiểm tra má phanh, đĩa phanh và dầu phanh.', 'CAR', 250000),
    ('DEMO-CAR-TIRE', N'Kiểm tra lốp và áp suất ô tô', N'Kiểm tra độ mòn, áp suất và tình trạng lốp.', 'CAR', 120000),
    ('DEMO-CAR-BATTERY', N'Kiểm tra ắc quy ô tô', N'Đo điện áp và kiểm tra khả năng nạp của ắc quy.', 'CAR', 100000),
    ('DEMO-CAR-AC', N'Kiểm tra điều hòa ô tô', N'Kiểm tra hoạt động và khả năng làm mát.', 'CAR', 180000),
    ('DEMO-BIKE-OIL', N'Thay dầu động cơ xe máy', N'Thay dầu động cơ theo khuyến nghị.', 'MOTORBIKE', 120000),
    ('DEMO-BIKE-BRAKE', N'Kiểm tra hệ thống phanh xe máy', N'Kiểm tra má phanh, đĩa phanh và dầu phanh.', 'MOTORBIKE', 80000),
    ('DEMO-BIKE-TIRE', N'Kiểm tra lốp và áp suất xe máy', N'Kiểm tra độ mòn, áp suất và tình trạng lốp.', 'MOTORBIKE', 50000),
    ('DEMO-BIKE-BATTERY', N'Kiểm tra ắc quy xe máy', N'Đo điện áp và kiểm tra khả năng nạp của ắc quy.', 'MOTORBIKE', 40000),
    ('DEMO-BIKE-DRIVE', N'Kiểm tra nhông sên dĩa xe máy', N'Kiểm tra độ chùng, bôi trơn và độ mòn nhông sên dĩa.', 'MOTORBIKE', 70000);

INSERT INTO dbo.services (code, name, description, vehicle_type, reference_price)
SELECT seed.code, seed.name, seed.description, seed.vehicle_type, seed.reference_price
FROM @seed seed
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.services existing WITH (UPDLOCK, HOLDLOCK) WHERE existing.code = seed.code
);

COMMIT TRANSACTION;
