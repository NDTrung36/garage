# Bàn giao: Xác nhận đặt lịch qua SMS/Zalo

Ngày cập nhật: 21/11/2026

## Trạng thái

- Nhánh làm việc: `codex/booking-notifications-sms-zalo`.
- Nhánh được tạo tại `52179cf`. Đã sửa bốn lỗi review: kiểm tra lại hạn và trạng thái dưới khóa, đối soát mã eSMS 100 thiếu SMSID hợp lệ, khôi phục kích thước trang API phụ tùng và tách suite Playwright Admin/Staff.
- Đã nghiệm thu ca hồi quy worker trên SQL Server. Còn bộ tích hợp SQL Server đầy đủ, luồng trình duyệt với backend thật và nghiệm thu eSMS.
- Không commit hoặc push.
- `cookie.txt` và `frontend/playwright.admin.config.ts` xuất hiện trong lúc kiểm tra; giữ nguyên, không đưa vào commit feature. Chưa đọc `cookie.txt` vì có thể chứa session.

## Bằng chứng và việc còn thiếu

| Hạng mục | Kết quả hiện tại |
|---|---|
| Frontend build/typecheck | Đạt: `npm run build`. |
| Backend toàn bộ unit/API test | `mvn test`: 177/177 đạt. Hai ca `InventoryApiTest` đã đạt. Ba ca mới kiểm mã 100 thiếu, trống hoặc có SMSID không hợp lệ. |
| SQL Server IT | 5/5 ca `BookingNotificationIT` đạt, bao gồm ca worker A ghi ACCEPTED sau khi worker B đọc ứng viên. Flyway áp V001–V010 trên DB tạm trống và DB đã được dọn sau lượt chạy. Chưa chạy toàn bộ profile hoặc ca nâng cấp V004. |
| Browser E2E | 5/5 Playwright SMS/Zalo với API giả. `--list` xác nhận cấu hình mặc định có 13 ca và suite Admin/Staff chỉ xuất hiện trong cấu hình riêng (12 ca, mới kiểm tra danh sách). Chưa nghiệm thu trình duyệt với backend/SQL Server thật. |
| eSMS sandbox / nhận tin thật | Chưa kiểm chứng. Chờ credential, Brandname và nội dung SMS được duyệt, Zalo OA/mẫu giao dịch được duyệt, số điện thoại test do garage kiểm soát. |
| Commit / push | Chưa thực hiện. |

## File chính

- Schema và contract: `backend/src/main/resources/db/migration/V010__create_booking_notifications.sql`, `backend/src/test/java/vn/garage/migration/FoundationMigrationIT.java`.
- API và transaction booking: `backend/src/main/java/vn/garage/repair/api/PublicBookingController.java`, `backend/src/main/java/vn/garage/repair/application/GuestBookingService.java`.
- Store, provider và worker: package `backend/src/main/java/vn/garage/repair/{domain,application,infrastructure}` với các lớp `BookingNotification*` và `EsmsBookingNotificationSender`.
- UI/test: `frontend/src/features/booking/BookingPage.tsx`, `frontend/src/features/booking/bookingApi.ts`, `frontend/e2e/booking-notification.spec.ts`.
- Tài liệu: requirements, architecture, ERD, README backend/frontend và [kế hoạch](xac-nhan-dat-lich-sms-zalo-plan.md).

## Tiếp tục từ đây

1. Chạy toàn bộ profile `mvn -Psqlserver-it verify` trên hai DB test riêng để xác nhận chạy lại Flyway và nâng V004 giữ fixture.
2. Nghiệm thu trình duyệt với backend thật và eSMS trên số test của garage. Bật từng kênh khi có kết quả nhận tin tương ứng. Đối soát `UNKNOWN` bằng `request_id`.
