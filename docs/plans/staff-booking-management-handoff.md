# Bàn giao: đổi lịch, hủy lịch và đánh dấu không đến

Ngày 20/11/2026 · Branch `codex/guest-booking-public-lookup` · [Kế hoạch](staff-booking-management-plan.md)

## Đã triển khai

- Backend có use cases cho reschedule/cancel/no-show, khóa slot trước booking, kiểm status/version, capacity/xe trùng/cửa sổ lịch, idempotency và audit cùng transaction.
- API Staff/Admin thêm `POST /api/staff/bookings/{id}/reschedule`, `/cancel`, `/no-show`; actor lấy từ session, có CSRF, key, no-store và error mapping.
- Staff UI tại `/staff/bookings` hiển thị hành động theo trạng thái, chọn slot mới, bắt lý do hủy và hỗ trợ retry cùng key/payload/version sau lỗi mạng.
- Không thêm migration: schema đã có `status_reason`, version booking, audit/idempotency và index ngăn xe trùng tại slot.
- Đã cập nhật đặc tả, kiến trúc, ERD và tạo plan/handoff riêng.

## Files của feature

- Backend: `backend/src/main/java/vn/garage/repair/{application/StaffBookingCommands.java,api/StaffBookingsController.java,api/RepairErrors.java,domain/BookingStore.java,domain/BookingSlotPolicy.java,infrastructure/JdbcBookingStore.java}`
- Backend tests: `backend/src/test/java/vn/garage/repair/{application/StaffBookingCommandsTest.java,api/StaffBookingsApiTest.java,api/RepairSecurityTest.java,infrastructure/StaffBookingManagementIT.java}`
- Frontend: `frontend/src/features/booking/{intakeApi.ts,BookingManagementForm.tsx,IntakePage.tsx}` và style trong `frontend/src/app/app.css`.
- Browser E2E: `frontend/e2e/repair-intake.spec.ts`.
- Tài liệu: `docs/requirements.md`, `docs/architecture.md`, `docs/erd.md`, plan và file này.

## Bằng chứng trước khi sửa review

| Lệnh/kiểm tra | Kết quả |
|---|---|
| `mvn -o "-Dmaven.repo.local=../.cache/maven" -Dtest=StaffBookingCommandsTest,StaffBookingsApiTest,RepairSecurityTest test` | Đạt: **17 test, 0 lỗi**; compile 48 test source, gồm SQL IT mới. |
| `npm run build` | Đạt: TypeScript và Vite production build. |
| `$env:E2E_BACKEND_PORT='18084'; npx playwright test --list` | Đạt: Playwright nạp và liệt kê 1 E2E test; đây chỉ là xác nhận source/config, chưa chạy browser flow. |
| `git diff --check` | Đạt; chỉ hiện cảnh báo Git chuẩn hóa LF/CRLF cho worktree Windows. |
| SQL Server `StaffBookingManagementIT` | Chưa chạy. Port SQL Server `127.0.0.1:51433` đang mở nhưng `MIGRATION_TEST_URL` chưa cấu hình; không xác định được DB test qua JDBC. |
| Playwright E2E | Chưa chạy browser vì chưa có backend test được cấu hình trỏ DB riêng. Cổng backend cần là cổng test riêng, không dùng 8080 mặc định. |

## Xử lý phát hiện review

- Form chỉ cho xác nhận sau khi đã tải thành công slot của đúng ngày. Danh sách tự cập nhật nút “Không đến” tại biên kết thúc slot.
- Yêu cầu chờ được lưu theo tài khoản và hiển thị độc lập với bộ lọc. UI cho xem lại khung giờ và lý do đã gửi, giữ key cùng payload nếu kết quả chưa rõ và chỉ xóa yêu cầu khi xác nhận được phản hồi hoặc lỗi nghiệp vụ.
- API kiểm tra version và trạng thái sau khi khóa, trước khi trả `SAME_SLOT`. Version chỉ nhận số nguyên không âm. Lý do được giới hạn sau khi cắt khoảng trắng. Thời gian trong kết quả quản lý lịch dùng chuỗi ISO 8601 UTC để phản hồi đầu và replay giữ cùng giá trị.
- Maven chạy 20 unit/API/security tests và 5 SQL Server integration tests, đều đạt. Hai ca cạnh tranh sử dụng transaction độc lập để kiểm tranh chỗ cuối và check-in đồng thời với hủy.
- `npm run build` đạt. `npm run test:e2e` trên Chromium đạt 4/4. Luồng chính dùng Spring Boot + SQL Server thật, kiểm đổi sang ngày khác, mất phản hồi sau commit, tải lại ở bộ lọc cũ, replay cùng key/body, hủy và ghi nhận không đến với fixture đã qua giờ. Ba ca browser giả lập đối chiếu lỗi tải slot, HTTP 200 hỏng và đổi tài khoản, cùng biên thời gian no-show.
- JDBC Windows Integrated Authentication kết nối được qua `localhost:51433`. Dùng DB riêng cho Maven verify và browser, áp Flyway V001–V009 rồi dọn DB sau khi chạy.

## Lưu ý cho người tiếp tục

- Hủy bắt buộc lý do sau trim; đổi lịch cho ghi chú tùy chọn; no-show dùng lý do cố định `Khách không đến`.
- Chỉ booking online còn `CONFIRMED` có thể đổi/hủy/no-show. Chuyển lịch khóa slot cũ và mới theo ID tăng dần; hủy/no-show khóa slot hiện tại rồi booking.
- Test IT dọn audit/idempotency/booking fixture của chính nó. Chỉ chạy trên database tên `garage_migration_test` hoặc hậu tố `_...` được xác nhận là test.
- Worktree đã có thay đổi khác trước feature này (identity, invoice, docs/identity-plan và CSS). Giữ nguyên các thay đổi đó; không reset hoặc dọn file ngoài phạm vi.
- Chưa commit/push.

