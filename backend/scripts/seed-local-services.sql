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

-- Seed realistic local service catalog entries by code, leaving existing Admin data intact.
-- Reference prices follow typical Vietnamese independent garage labor/package rates (VND).
DECLARE @seed TABLE (
    code VARCHAR(40) NOT NULL,
    name NVARCHAR(150) NOT NULL,
    description NVARCHAR(1000) NOT NULL,
    vehicle_type VARCHAR(10) NOT NULL,
    reference_price DECIMAL(18,0) NOT NULL
);

INSERT INTO @seed (code, name, description, vehicle_type, reference_price)
VALUES
    -- Ô tô (CAR)
    ('DV-OT-KIEM-TRA-TQ', N'Kiểm tra tổng quát ô tô', N'Kiểm tra 20 hạng mục cơ bản: động cơ, hệ thống gầm, phanh, lốp, ắc quy, đèn và các mức dung dịch.', 'CAR', 150000),
    ('DV-OT-THAY-DAU', N'Công thay dầu nhớt & lọc dầu ô tô', N'Xả dầu động cơ cũ, kiểm tra rò rỉ gầm, thay lọc dầu, châm dầu mới và cài đặt lại nhắc bảo dưỡng (chưa gồm vật tư).', 'CAR', 100000),
    ('DV-OT-BD-PHANH', N'Bảo dưỡng hệ thống phanh 4 bánh ô tô', N'Tháo vệ sinh cụm phanh 4 bánh, kiểm tra má phanh, đĩa phanh, tra mỡ ắc phanh chịu nhiệt.', 'CAR', 400000),
    ('DV-OT-LANG-DIA', N'Láng đĩa phanh ô tô (1 đĩa)', N'Láng phẳng bề mặt đĩa phanh bị xước hoặc gợn sóng, giảm rung giật khi phanh.', 'CAR', 250000),
    ('DV-OT-DIEU-HOA', N'Vệ sinh nội soi dàn lạnh điều hòa ô tô', N'Nội soi làm sạch dàn lạnh không tháo táp-lô, khử mùi ẩm mốc và kiểm tra hiệu suất làm mát.', 'CAR', 450000),
    ('DV-OT-NAP-GAS', N'Kiểm tra & nạp gas điều hòa ô tô (R134a)', N'Hút chân không, kiểm tra rò rỉ đường ống và nạp gas điều hòa R134a đúng áp suất tiêu chuẩn.', 'CAR', 450000),
    ('DV-OT-VA-LOP', N'Vá lốp trong (vá nấm) ô tô', N'Tháo lốp bằng máy, vá nấm từ mặt trong và kiểm tra độ kín khí cho một lỗ thủng.', 'CAR', 80000),
    ('DV-OT-DAO-LOP-CBD', N'Đảo lốp & cân bằng động 4 bánh ô tô', N'Đảo vị trí 4 bánh theo khuyến nghị và cân bằng động chống rung vô lăng ở tốc độ cao.', 'CAR', 250000),
    ('DV-OT-CAN-THUOC-LAI', N'Cân chỉnh thước lái & góc đặt bánh xe 3D', N'Cân chỉnh độ chụm và góc đặt bánh xe trên máy 3D, khắc phục nhao lái và mòn lốp lệch.', 'CAR', 450000),
    ('DV-OT-AC-QUY', N'Kiểm tra ắc quy & hệ thống sạc ô tô', N'Đo điện áp, dòng khởi động CCA, kiểm tra máy phát và vệ sinh cọc bình ắc quy.', 'CAR', 100000),
    ('DV-OT-NUOC-LAM-MAT', N'Công súc rửa két nước & thay nước làm mát ô tô', N'Xả nước cũ, súc rửa hệ thống làm mát, châm nước làm mát mới và xả e (chưa gồm dung dịch).', 'CAR', 250000),
    ('DV-OT-DAU-HOP-SO', N'Công thay dầu hộp số tự động ô tô', N'Thay dầu hộp số tự động bằng máy chuyên dụng hoặc xả đáy, kiểm tra mức dầu chuẩn (chưa gồm dầu hộp số).', 'CAR', 350000),

    -- Xe máy (MOTORBIKE)
    ('DV-XM-KIEM-TRA-TQ', N'Bảo dưỡng & kiểm tra tổng quát xe máy', N'Kiểm tra toàn diện phanh, lốp, nhông sên hoặc bộ nồi, đèn, còi, ắc quy, lọc gió và hệ thống lái.', 'MOTORBIKE', 120000),
    ('DV-XM-THAY-NHOT', N'Công thay nhớt máy / nhớt láp xe máy', N'Xả nhớt cũ, vệ sinh ốc xả và lưới lọc, châm nhớt mới đúng dung tích (chưa gồm nhớt).', 'MOTORBIKE', 30000),
    ('DV-XM-VE-SINH-NOI', N'Vệ sinh nồi xe tay ga', N'Tháo vệ sinh chuông nồi, bố ba càng, bi nồi, kiểm tra dây curoa và tra mỡ chịu nhiệt.', 'MOTORBIKE', 150000),
    ('DV-XM-KIM-PHUN', N'Vệ sinh kim phun FI & họng ga xe máy', N'Vệ sinh họng ga, súc rửa kim phun xăng điện tử bằng máy siêu âm và cài đặt lại cảm biến.', 'MOTORBIKE', 150000),
    ('DV-XM-BD-PHANH', N'Bảo dưỡng hệ thống phanh xe máy', N'Vệ sinh cùm phanh, heo dầu, kiểm tra độ mòn má phanh, đĩa phanh và căn chỉnh hành trình phanh.', 'MOTORBIKE', 70000),
    ('DV-XM-DAU-PHANH', N'Thay dầu phanh & xả e phanh đĩa xe máy', N'Xả dầu phanh cũ, thay dầu phanh DOT4 mới và xả gió hệ thống phanh thủy lực.', 'MOTORBIKE', 80000),
    ('DV-XM-VA-LOP', N'Vá lốp & kiểm tra áp suất xe máy', N'Vá lốp trong hoặc lốp không săm, kiểm tra van hơi và bơm đúng áp suất tiêu chuẩn.', 'MOTORBIKE', 40000),
    ('DV-XM-AC-QUY', N'Kiểm tra ắc quy & hệ thống sạc xe máy', N'Đo điện áp bình ắc quy, kiểm tra cuộn điện, bộ sạc và vệ sinh đầu cọc bình.', 'MOTORBIKE', 40000),
    ('DV-XM-DUONG-SEN', N'Vệ sinh, tăng chỉnh & xịt dưỡng nhông sên dĩa', N'Rửa sạch cặn bẩn trên sên, tăng chỉnh độ chùng tiêu chuẩn và xịt dung dịch dưỡng sên.', 'MOTORBIKE', 50000),
    ('DV-XM-NUOC-LAM-MAT', N'Công súc rửa & thay nước làm mát xe máy', N'Xả nước cũ, vệ sinh két nước làm mát, châm dung dịch mới và xả gió (chưa gồm nước làm mát).', 'MOTORBIKE', 60000),
    ('DV-XM-THAY-LOP', N'Công tháo lắp thay lốp xe máy (1 bánh)', N'Tháo bánh, ra vào lốp mới bằng máy chuyên dụng và cân chỉnh phanh sau khi lắp (chưa gồm lốp).', 'MOTORBIKE', 40000),

    -- Dùng chung (BOTH)
    ('DV-CHUNG-KIEM-TRA-DIEN', N'Kiểm tra hệ thống điện, đèn & còi', N'Kiểm tra cầu chì, công tắc, hệ thống đèn chiếu sáng, xi-nhan và còi cho ô tô hoặc xe máy.', 'BOTH', 80000);

INSERT INTO dbo.services (code, name, description, vehicle_type, reference_price)
SELECT seed.code, seed.name, seed.description, seed.vehicle_type, seed.reference_price
FROM @seed seed
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.services existing WITH (UPDLOCK, HOLDLOCK) WHERE existing.code = seed.code
);

COMMIT TRANSACTION;
