# Kế hoạch triển khai quản lý lịch hẹn của Staff

Ngày lập 20/11/2026 · Trạng thái **đã sửa review và kiểm thử SQL Server, E2E** · Branch `codex/guest-booking-public-lookup` · [Bàn giao](staff-booking-management-handoff.md)

## 1. Mục tiêu và phạm vi

Trên trang `/staff/bookings`, Staff/Admin có thể đổi slot, hủy hoặc đánh dấu không đến cho booking online đang `CONFIRMED`. Mọi lệnh kiểm tra lại trạng thái/version trong transaction, giữ thứ tự khóa của booking, ghi audit và hỗ trợ retry idempotent. Walk-in, booking đã tiếp nhận hoặc đã hoàn tất không được dùng các thao tác này.

| Thao tác | Điều kiện và kết quả |
|---|---|
| Đổi lịch | Chọn slot khác còn chỗ, cùng loại xe, chưa đóng, đủ lead time và trong giới hạn ngày đặt. Không vượt capacity. Ghi chú tùy chọn, tối đa 500 ký tự; lịch vẫn `CONFIRMED`, slot/version đổi. |
| Hủy lịch | Chỉ `ONLINE/CONFIRMED`; lý do bắt buộc, tối đa 500 ký tự sau trim. Chuyển `CANCELLED`, giữ slot làm lịch sử và nhả chỗ. |
| Không đến | Chỉ `ONLINE/CONFIRMED` sau khi `ends_at` đã qua theo `Asia/Ho_Chi_Minh`. Server đặt lý do cố định `Khách không đến`, chuyển `NO_SHOW` và nhả chỗ. |

## 2. Đối chiếu code/schema trước khi sửa

- `docs/requirements.md` đã quy định chuyển lịch và no-show, nhưng cần chốt trường hợp hủy cùng chính sách reason, cập nhật AC-07 và đồng bộ hợp đồng API.
- `docs/architecture.md` đã liệt kê ba route dự kiến và quy tắc slot → booking; cần nói rõ đường hủy/no-show, API payload, lỗi, audit và idempotency.
- `bookings.status_reason`, `bookings.version`, `audit_logs`, `idempotency_records` và filtered unique index cho xe/slot đã có từ migration nền. Không cần migration mới nếu code xác nhận đúng.
- Đường lấy slot cần tái dùng `BookingSlotRepository.lockForBooking` để khóa settings rồi slot và đếm capacity; không tạo đường ghi dựa trên kết quả GET public.
- UI Staff nằm trong `IntakePage.tsx`; dùng API client nội bộ cho POST/CSRF và public client chỉ đọc slot.

## 3. Quyết định nghiệp vụ đã chốt

| Chủ đề | Quyết định |
|---|---|
| Lý do hủy | Bắt buộc, trim khoảng trắng, 1–500 ký tự. |
| Lý do đổi lịch | Tùy chọn, tối đa 500 ký tự; null nếu bỏ trống. |
| Lý do no-show | Server tự ghi `Khách không đến`; request không nhận reason. |
| Đối tượng thao tác | Booking `ONLINE/CONFIRMED` có slot; không tác động walk-in, checked-in hay completed. |
| Tranh chấp | Request kiểm version sau khi khóa slot/booking; lỗi trạng thái/version trả 409, không sửa booking. |
| Retry | Mỗi ý định có key và payload riêng. Khi mất phản hồi, giữ key, payload và expectedVersion để retry; cùng key khác payload bị từ chối. |
| Audit | Ghi actor, action, reason và snapshot trạng thái/slot/giờ/version trong transaction nghiệp vụ. Không đưa PII vào snapshot. |

## 4. Subtask triển khai

### BKM-01 · Nghiệp vụ và persistence

**Files:**

- `backend/src/main/java/vn/garage/repair/domain/BookingStore.java`
- `backend/src/main/java/vn/garage/repair/domain/BookingSlotPolicy.java`
- `backend/src/main/java/vn/garage/repair/infrastructure/JdbcBookingStore.java`
- `backend/src/main/java/vn/garage/repair/application/StaffBookingCommands.java`

**Các bước:**

1. Bổ sung hợp đồng khóa booking và cập nhật guarded bởi `status + expectedVersion`; adapter SQL đọc snapshot booking bằng `UPDLOCK,HOLDLOCK` và cập nhật slot/status/reason/version cùng thời điểm UTC.
2. Tách kiểm tra cửa sổ đặt (loại xe, đóng slot, lead-time, ngày tối đa) khỏi kiểm tra capacity để dùng lại cho reschedule mà không đếm lượt hai lần.
3. Tạo use case reschedule, cancel, no-show, chạy trong `IdempotencyExecutor` theo actor/use-case scope.
4. Reschedule đọc slot gợi ý, khóa slot cũ/mới tăng dần, rồi khóa booking và đọc lại status/version. Kiểm tra cửa sổ, xe trùng ở đích và capacity trước update.
5. Cancel/no-show khóa slot hiện tại rồi booking. Cancel cần reason; no-show so thời gian garage với `endsAt` và dùng reason cố định.
6. Ghi audit trước/sau trong cùng transaction; chỉ bắt lỗi unique/constraint tại update cuối để dịch thành conflict và rollback toàn bộ.

**Kiểm thử:** `StaffBookingCommandsTest`; `StaffBookingManagementIT` trên SQL Server với replay, release capacity, reason, cửa sổ thời gian và audit.

**Tiêu chí đạt:** chỉ booking online confirmed đổi trạng thái; slot đầy/trùng xe/slot không hợp lệ/stale không làm thay đổi booking; lỗi no-show sớm không commit key/audit; retry trả cùng kết quả và không nhân đôi audit.

**Trạng thái:** unit test và SQL Server IT đã chạy đạt, gồm tranh chỗ cuối và check-in đồng thời với hủy.

### BKM-02 · Hợp đồng HTTP và bảo mật

**Files:**

- `backend/src/main/java/vn/garage/repair/api/StaffBookingsController.java`
- `backend/src/main/java/vn/garage/repair/api/RepairErrors.java`
- `backend/src/test/java/vn/garage/repair/api/StaffBookingsApiTest.java`
- `backend/src/test/java/vn/garage/repair/api/RepairSecurityTest.java`

**Các bước:**

1. Thêm POST `/api/staff/bookings/{id}/reschedule`, `/cancel`, `/no-show`, validate ID/reason/version và yêu cầu `Idempotency-Key`.
2. Lấy actor từ `GaragePrincipal`, không nhận actor từ request; trả no-store và kết quả booking mới.
3. Dùng lỗi 400 cho input/key sai; 404 nếu booking không tồn tại; 409 cho stale/state/slot/capacity/duplicate/no-show sớm/idempotency conflict; 503 cho yêu cầu đang chờ.
4. Kiểm CSRF và role qua SecurityFilterChain; Guest không tới được use case.

**Kiểm thử:** MockMvc trong `StaffBookingsApiTest` cho body, actor, key, no-store, reason và CSRF; `RepairSecurityTest` cho Guest, Staff/Admin và session lỗi thời.

**Tiêu chí đạt:** endpoint chỉ ghi khi session hợp lệ và có CSRF; actor luôn là user đăng nhập; lỗi nghiệp vụ trả mã ổn định.

**Trạng thái:** đã triển khai; unit/API/security tests đã chạy.

### BKM-03 · Giao diện Staff

**Files:**

- `frontend/src/features/booking/intakeApi.ts`
- `frontend/src/features/booking/BookingManagementForm.tsx`
- `frontend/src/features/booking/IntakePage.tsx`
- `frontend/src/app/app.css`

**Các bước:**

1. Thêm types/API cho kết quả quản lý booking; availability dùng public GET slot, lệnh ghi dùng `api()` để gửi session + CSRF.
2. Chỉ hiện đổi/hủy cho online confirmed; chỉ hiện no-show sau khi browser thấy giờ kết thúc đã qua. Server vẫn là nguồn quyết định cuối.
3. Form đổi lịch lọc slot hiện tại, cho chọn ngày/slot khác, ghi chú tùy chọn; form hủy bắt nhập lý do; no-show dùng nội dung cố định.
4. Khi nhận 409 stale/state, đóng form và tải danh sách mới để Staff đối chiếu. Khi kết quả thành công, hiển thị status và tải lại list.
5. Trên lỗi mạng/5xx, lưu key, payload và expectedVersion theo booking/action trong `sessionStorage`; retry dùng đúng request cũ.

**Kiểm thử:** `npm run build`; E2E SC-14 mở rộng để đổi lịch, mô phỏng server commit rồi mất phản hồi, retry cùng key/body, hủy có reason và xác nhận slot được nhả.

**Tiêu chí đạt:** thao tác chỉ xuất hiện ở đúng trạng thái; không gửi khi thiếu reason/slot; retry giữ nguyên key/body; list phản ánh trạng thái sau commit.

**Trạng thái:** build và Chromium đã chạy đạt, gồm ca backend và SQL Server thật.

### BKM-04 · Đồng bộ tài liệu và nghiệm thu

**Files:**

- `docs/requirements.md`
- `docs/architecture.md`
- `docs/erd.md`
- `docs/plans/staff-booking-management-plan.md`
- `docs/plans/staff-booking-management-handoff.md`

**Các bước:**

1. Đồng bộ policy reason, trạng thái, capacity, version, audit, idempotency và API routes.
2. Chạy unit/API/security tests, compile test source và frontend build.
3. Cấp riêng DB `garage_migration_test`, chạy SQL IT; sau đó chạy Playwright E2E với backend trỏ vào DB test dùng một lần.
4. Đối chiếu booking trước/sau, version, `status_reason`, slot used, audit và idempotency row. Ghi lệnh/kết quả cùng giới hạn còn lại vào handoff.

**Tiêu chí đạt:** backend unit/API/security và frontend build xanh; SQL Server transaction test và browser E2E thật xanh; không dùng H2 để tuyên bố đúng khóa SQL Server.

**Trạng thái:** tài liệu đã đồng bộ và bàn giao ghi kết quả SQL Server và E2E.

## 5. Hợp đồng endpoint

| Endpoint (prefix `/api`) | Body | Kết quả 200 |
|---|---|---|
| `POST /staff/bookings/{id}/reschedule` | `{expectedVersion,targetSlotId,reason?}` + `Idempotency-Key` | `{bookingId,bookingCode,bookingStatus,bookingVersion,slotId,startsAt,endsAt}` |
| `POST /staff/bookings/{id}/cancel` | `{expectedVersion,reason}` + `Idempotency-Key` | Cùng response; `bookingStatus=CANCELLED`. |
| `POST /staff/bookings/{id}/no-show` | `{expectedVersion}` + `Idempotency-Key` | Cùng response; `bookingStatus=NO_SHOW`. |

Các route yêu cầu session Staff/Admin, CSRF và `Cache-Control: no-store`. `expectedVersion` là số không âm; ID là chuỗi số nguyên dương. `targetSlotId` là chuỗi ID. Reason sau trim tối đa 500 ký tự.

## 6. Ma trận nghiệm thu

| Case | Kết quả mong đợi |
|---|---|
| Đổi sang slot còn chỗ, loại xe đúng | Slot đổi, status vẫn CONFIRMED, version +1, audit một dòng. |
| Đổi sang cùng slot/slot đóng/sai loại/ngoài cửa sổ | 409, slot và version giữ nguyên. |
| Đổi sang slot đầy hoặc xe đã giữ chỗ ở slot đích | 409, lịch cũ giữ nguyên. |
| Hủy không reason/whitespace | 400, không audit/idempotency commit. |
| Hủy hợp lệ hoặc đánh dấu no-show sau `endsAt` | Status terminal, reason đúng, capacity giảm một và audit một dòng. |
| No-show trước hoặc đúng thời điểm kết thúc | 409 `NO_SHOW_TOO_EARLY`, booking còn CONFIRMED. |
| No-show WALK_IN, booking checked-in/completed/cancelled | 409 state conflict. |
| Hai lệnh cạnh tranh cùng booking | Một request có thể commit; request còn lại nhận stale/state conflict, không chuyển lùi dữ liệu. |
| Retry cùng key và cùng payload | Replay response cũ, chỉ một update/audit. Cùng key khác payload trả `IDEMPOTENCY_CONFLICT`. |
| Guest, thiếu CSRF, thiếu key | Lần lượt 401, 403, 400; use case không được gọi. |
| E2E mất response sau commit | UI giữ key/body/version và retry nhận lại kết quả cũ. |

## 7. Lệnh chạy

```powershell
# Backend unit/API/security; chạy từ backend/
mvn -o "-Dmaven.repo.local=../.cache/maven" "-Dtest=StaffBookingCommandsTest,StaffBookingsApiTest,RepairSecurityTest" test

# SQL Server IT; cần MIGRATION_TEST_URL tới garage_migration_test riêng
mvn -o "-Dmaven.repo.local=../.cache/maven" -Psqlserver-it "-Dit.test=StaffBookingManagementIT" verify

# Frontend build; chạy từ frontend/
npm run build

# E2E cần backend thật trên cổng riêng và DB test dùng một lần
$env:E2E_BACKEND_PORT='18084'; npm run test:e2e
```

