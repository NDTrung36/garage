# Xác nhận đặt lịch sửa xe qua SMS/Zalo

Ngày lập: 21/11/2026. Phạm vi là một tin xác nhận gửi ngay sau khi khách đặt lịch online thành công. Đây không phải tin nhắc trước giờ hẹn.

## Hành vi đã chốt

- Form `/booking` mặc định **Không nhận tin**. Khách có thể chọn SMS hoặc Zalo; dùng số điện thoại nhập trong booking.
- Backend chỉ công bố kênh đã bật và đủ cấu hình. Nếu API danh sách kênh lỗi, khách vẫn đặt được.
- Ghi yêu cầu gửi trong transaction tạo booking, gọi nhà cung cấp sau commit. Tin gồm tên garage, mã booking và giờ hẹn `Asia/Ho_Chi_Minh`.
- Đổi slot, hủy, check-in hoặc hết hạn trước khi worker claim thì bỏ hàng chờ. Không gửi tin cho đổi lịch, hủy, check-in, walk-in hay `NO_SHOW`; garage chủ động gọi khách không đến.
- Một kênh cho mỗi booking. Không fallback giữa SMS và Zalo. Cấu hình và gửi thật mặc định tắt.
- Dùng eSMS. Brandname/nội dung SMS và Zalo OA/mẫu giao dịch phải được garage/eSMS/Zalo duyệt trước khi bật production.

## Trình tự triển khai

### XN-01 · Schema hàng chờ — `backend/src/main/resources/db/migration/V010__create_booking_notifications.sql`

- **Các bước:** Tạo `dbo.booking_notifications` với PK/FK `booking_id`, unique `request_id`, channel, booking version, trạng thái, bộ đếm thử, giờ slot, thời điểm thử/lưu/hết hạn, lease token, ID nhà cung cấp và mã kết quả. Dùng `DATETIMEOFFSET(3)` UTC. Thêm CHECK cho channel/status/attempt/lease, index hàng đến hạn và lease hết hạn. Không lưu PII, không backfill. Cập nhật migration README, ERD và contract `FoundationMigrationIT`.
- **Test:** `FoundationMigrationIT` kiểm metadata, FK, unique, CHECK; áp V001–V010 trên DB trống, rerun 0 migration và nâng fixture V004 qua V010 trên DB riêng.
- **Đạt khi:** Booking fixture còn nguyên, bảng mới rỗng, schema đúng contract trên SQL Server.

### XN-02 · Ghi hàng chờ cùng booking

- **Files:** `backend/src/main/java/vn/garage/repair/api/PublicBookingController.java`, `.../api/PublicBookingErrors.java`, `.../domain/GuestBookingRequest.java`, `.../application/GuestBookingService.java`; thêm `.../domain/BookingNotificationChannel.java`, `.../domain/BookingNotificationStore.java`, `.../infrastructure/JdbcBookingNotificationStore.java`.
- **Các bước:** Cho phép `notificationChannel` là `SMS`, `ZALO`, null hoặc bỏ trường; giá trị khác trả `400 INVALID_NOTIFICATION_CHANNEL`. Giữ payload hash JSON cũ khi khách không chọn để replay idempotency cũ còn hạn; khi chọn thì thêm kênh vào hash. Sau khi lưu booking/dịch vụ, insert đúng một hàng PENDING trong cùng transaction; giữ version/slot/request UUID, thử ngay và hết hạn ở mốc sớm hơn giữa 15 phút và giờ hẹn. Worker đọc điện thoại từ snapshot booking.
- **Test:** `GuestBookingRequestTest`, `PublicBookingApiTest`, `GuestBookingServiceTest`, `BookingNotificationIT`: request sai, default opt-out, cùng key/body replay, cùng key đổi kênh trả 409, rollback, đồng thời không tạo hàng trùng; tra cứu public không lộ liên hệ.
- **Đạt khi:** Thành công có lựa chọn tạo đúng một hàng commit cùng booking; bỏ qua không tạo hàng; lỗi nghiệp vụ không để lại booking/customer/xe/hàng chờ dở dang.

### XN-03 · eSMS và cấu hình kênh

- **Files:** `.../application/BookingNotificationSender.java`, `.../infrastructure/EsmsBookingNotificationSender.java`, `.../infrastructure/BookingNotificationConfiguration.java`, `.../infrastructure/BookingNotificationClientConfiguration.java`, `backend/src/main/resources/application.yml`, `backend/.env.example`, `PublicBookingController.java`.
- **Các bước:** Thêm `GET /api/public/booking-notification-channels` với `Cache-Control: no-store`; mặc định hai cờ tắt. Chỉ quảng bá kênh bật và đủ cấu hình. Dùng `RestClient`, timeout kết nối 2 giây/đọc 5 giây, chuyển `+84` thành `0` trong adapter, gửi SMS CSKH và Zalo template. Dùng UUID `request_id` làm RequestId qua mọi lần thử; bỏ SendDate để gửi ngay. Không log credential, số đầy đủ, nội dung hay response thô.
- **Test:** `EsmsBookingNotificationSenderTest` với HTTP stub: endpoint, JSON, giờ Việt Nam, chuẩn hóa số, timeout và phân loại phản hồi. `PublicBookingApiTest` kiểm API public chỉ thấy kênh đủ cấu hình.
- **Đạt khi:** `100` có SMSID cho kết quả ACCEPTED; `124` là UNKNOWN; lỗi cấu hình/template/số bị từ chối không retry; không có bí mật/PII trong log hoặc API.

### XN-04 · Worker, lease và retry

- **Files:** `.../application/BookingNotificationDispatcher.java`, `.../infrastructure/BookingNotificationJob.java`, hoàn thiện `JdbcBookingNotificationStore.java` và cấu hình worker.
- **Các bước:** Job mỗi 5 giây, tối đa 5 hàng/lượt. Transaction nhận việc khóa booking trước rồi hàng chờ; xác minh booking online, CONFIRMED, version/slot còn khớp, hạn gửi và cấu hình kênh. Tăng attempt, tạo lease 30 giây, commit trước khi gọi eSMS. Ghi kết quả transaction riêng theo lease token. Retry cùng RequestId sau 15 rồi 60 giây, tối đa 3 lần và trong hạn; lỗi không rõ kết quả/lease hết hạn chuyển UNKNOWN khi không còn retry an toàn.
- **Test:** `BookingNotificationDispatcherTest` dùng Clock cố định. `BookingNotificationIT` dùng hai kết nối SQL Server để kiểm claim cạnh tranh, rollback, restart/lease hết hạn, token cũ, đổi trạng thái booking và kết quả timeout.
- **Đạt khi:** Không gửi trước commit; một worker claim mỗi hàng; worker cũ không sửa trạng thái mới; lỗi gửi không đổi kết quả booking và không kích hoạt kênh khác.

### XN-05 · Lựa chọn của khách

- **Files:** `frontend/src/features/booking/BookingPage.tsx`, `frontend/src/features/booking/bookingApi.ts`, `frontend/e2e/booking-notification.spec.ts`.
- **Các bước:** Tải danh sách kênh độc lập với slot/dịch vụ. Hiện nhóm radio opt-in chỉ khi có kênh; mặc định không nhận; giải thích gửi tới số trên form. Lỗi API không chặn booking. Lựa chọn đi vào body trước khi tính lại idempotency key. Giữ mã booking trên success, không khẳng định tin đã giao.
- **Test:** `npm run build`; Chromium test mặc định opt-out, chọn kênh/payload, API kênh lỗi, retry giữ cùng key/body.
- **Đạt khi:** Kênh không tải được vẫn đặt lịch; đổi lựa chọn tạo key mới; cùng lựa chọn retry giữ body/key.

### XN-06 · Tài liệu và nghiệm thu vận hành

- **Files:** `docs/requirements.md`, `docs/architecture.md`, `docs/erd.md`, `backend/README.md`, `frontend/README.md`, kế hoạch và handoff này.
- **Các bước:** Ghi API, hành vi bỏ gửi, schema, thứ tự khóa, cách kiểm hàng lỗi và đối soát UNKNOWN theo RequestId. Ghi cách tắt từng kênh. Chạy toàn bộ unit, SQL Server IT, frontend build và E2E. Sau khi được duyệt Brandname/OA/mẫu, chạy sandbox và nhận một SMS/Zalo trên thiết bị test trước khi bật cho khách.
- **Đạt khi:** `mvn test`, `mvn -Psqlserver-it verify`, `npm run build`, `npm run test:e2e -- booking-notification.spec.ts` và `git diff --check` đạt. Với mỗi kênh có bằng chứng nhận tin thật trên thiết bị test; mã 100 hoặc sandbox riêng lẻ không chứng minh khách đã nhận.

## Lệnh kiểm tra

Chạy từ `backend/`:

```powershell
mvn test
mvn -Psqlserver-it verify
```

Chạy từ `frontend/`:

```powershell
npm run build
$env:E2E_BACKEND_PORT = '18086'
npm run test:e2e -- booking-notification.spec.ts
```

Dùng database test riêng qua `MIGRATION_TEST_URL` và `MIGRATION_TEST_V004_URL`. Không chạy SQL Server IT trên DB dùng chung hoặc production.
