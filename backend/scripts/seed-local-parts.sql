SET NOCOUNT ON;
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;
SET XACT_ABORT ON;

BEGIN TRANSACTION;

-- Seed realistic local parts catalog entries by code, leaving existing Admin data intact.
-- If an active ADMIN user exists, records opening stock via stock_movements (RECEIPT);
-- otherwise inserts parts with stock_quantity = 0 to preserve ledger invariants.
DECLARE @actorId BIGINT = (SELECT TOP 1 id FROM dbo.users WHERE role = 'ADMIN' AND active = 1 ORDER BY id);

DECLARE @seed TABLE (
    code VARCHAR(40) NOT NULL,
    name NVARCHAR(150) NOT NULL,
    unit NVARCHAR(30) NOT NULL,
    vehicle_type VARCHAR(10) NOT NULL,
    reference_price DECIMAL(18,0) NOT NULL,
    initial_stock DECIMAL(18,3) NOT NULL
);

INSERT INTO @seed (code, name, unit, vehicle_type, reference_price, initial_stock)
VALUES
    -- Ô tô (CAR)
    ('OT-NHOT-5W30', N'Dầu động cơ ô tô bán tổng hợp 5W-30 (can 4L)', N'can', 'CAR', 680000, 18.000),
    ('OT-NHOT-FULL-5W30', N'Dầu động cơ ô tô tổng hợp toàn phần 5W-30 (can 4L)', N'can', 'CAR', 1150000, 12.000),
    ('OT-LOC-DAU', N'Lọc dầu động cơ ô tô', N'cái', 'CAR', 140000, 20.000),
    ('OT-LOC-GIO', N'Lọc gió động cơ ô tô', N'cái', 'CAR', 220000, 12.000),
    ('OT-LOC-LANH', N'Lọc gió điều hòa ô tô (than hoạt tính)', N'cái', 'CAR', 190000, 8.000),
    ('OT-MA-PHANH', N'Má phanh trước ô tô (bộ 2 bánh)', N'bộ', 'CAR', 850000, 4.000),
    ('OT-MA-PHANH-SAU', N'Má phanh sau ô tô (bộ 2 bánh)', N'bộ', 'CAR', 680000, 6.000),
    ('OT-BUGI-IRIDIUM', N'Bugi Iridium ô tô (Denso/NGK)', N'cái', 'CAR', 320000, 24.000),
    ('OT-GAT-MUA', N'Bộ chổi gạt mưa trước ô tô (cặp 2 cây)', N'bộ', 'CAR', 280000, 10.000),
    ('OT-AC-QUY-45AH', N'Bình ắc quy khô ô tô 12V-45Ah (GS/Varta)', N'bình', 'CAR', 1350000, 5.000),
    ('OT-AC-QUY-60AH', N'Bình ắc quy khô ô tô 12V-60Ah (GS/Varta)', N'bình', 'CAR', 1750000, 4.000),
    ('OT-NUOC-LAM-MAT', N'Nước làm mát động cơ ô tô pha sẵn (1L)', N'lít', 'CAR', 150000, 30.000),
    ('OT-DAU-HOP-SO-AT', N'Dầu hộp số tự động ô tô ATF (1L)', N'lít', 'CAR', 340000, 20.000),
    ('OT-LOP-R15', N'Lốp ô tô phổ thông R15 (185/60R15)', N'quả', 'CAR', 1550000, 8.000),

    -- Xe máy (MOTORBIKE)
    ('XM-NHOT-SO', N'Dầu nhớt xe số bán tổng hợp 10W-40 (0.8L)', N'chai', 'MOTORBIKE', 115000, 30.000),
    ('XM-NHOT-GA', N'Dầu nhớt xe tay ga bán tổng hợp 10W-30 (0.8L)', N'chai', 'MOTORBIKE', 145000, 30.000),
    ('XM-NHOT-LAP', N'Nhớt hộp số (nhớt láp) xe tay ga (120ml)', N'tuýp', 'MOTORBIKE', 65000, 25.000),
    ('XM-BUGI', N'Bugi xe máy phổ thông (NGK/Denso)', N'cái', 'MOTORBIKE', 65000, 30.000),
    ('XM-LOC-GIO', N'Lọc gió xe máy phổ thông', N'cái', 'MOTORBIKE', 95000, 15.000),
    ('XM-MA-PHANH', N'Má phanh đĩa xe máy', N'bộ', 'MOTORBIKE', 130000, 12.000),
    ('XM-MA-PHANH-DUM', N'Má phanh cơ (tang trống) xe máy', N'bộ', 'MOTORBIKE', 85000, 15.000),
    ('XM-DAY-DAI', N'Dây curoa (dây đai) xe tay ga', N'cái', 'MOTORBIKE', 420000, 3.000),
    ('XM-BI-NOI', N'Bộ bi nồi xe tay ga (6 viên)', N'bộ', 'MOTORBIKE', 160000, 10.000),
    ('XM-NHONG-SEN', N'Bộ nhông sên dĩa xe số phổ thông', N'bộ', 'MOTORBIKE', 290000, 5.000),
    ('XM-AC-QUY-5AH', N'Bình ắc quy khô xe máy 12V-5Ah (GS)', N'bình', 'MOTORBIKE', 390000, 8.000),
    ('XM-LOP-KHONG-SAM', N'Lốp không săm xe tay ga phổ thông (90/90-14)', N'quả', 'MOTORBIKE', 450000, 8.000),

    -- Dùng chung (BOTH)
    ('PT-DAU-PHANH-DOT4', N'Dầu phanh thủy lực DOT4 (chai 500ml)', N'chai', 'BOTH', 140000, 16.000),
    ('PT-BONG-DEN-LED', N'Bóng đèn pha/tín hiệu tiêu chuẩn (12V)', N'cái', 'BOTH', 90000, 20.000);

DECLARE @inserted TABLE (
    id BIGINT NOT NULL,
    code VARCHAR(40) NOT NULL
);

INSERT INTO dbo.parts (code, name, unit, vehicle_type, reference_price, stock_quantity, active, version)
OUTPUT INSERTED.id, INSERTED.code INTO @inserted (id, code)
SELECT
    seed.code,
    seed.name,
    seed.unit,
    seed.vehicle_type,
    seed.reference_price,
    CASE WHEN @actorId IS NOT NULL THEN seed.initial_stock ELSE 0.000 END,
    1,
    CASE WHEN @actorId IS NOT NULL THEN 1 ELSE 0 END
FROM @seed seed
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.parts existing WITH (UPDLOCK, HOLDLOCK) WHERE existing.code = seed.code
);

IF @actorId IS NOT NULL
BEGIN
    INSERT INTO dbo.stock_movements (
        part_id, repair_item_id, original_issue_id, movement_type,
        quantity_delta, quantity_before, quantity_after, reason, note, created_by
    )
    SELECT
        ins.id,
        NULL,
        NULL,
        'RECEIPT',
        seed.initial_stock,
        0.000,
        seed.initial_stock,
        N'Nhập tồn đầu kỳ danh mục phụ tùng',
        NULL,
        @actorId
    FROM @inserted ins
    JOIN @seed seed ON seed.code = ins.code
    WHERE seed.initial_stock > 0;
END
ELSE
BEGIN
    PRINT N'Chưa có tài khoản ADMIN đang hoạt động nên phụ tùng mới được khởi tạo với tồn kho = 0.';
END

COMMIT TRANSACTION;
