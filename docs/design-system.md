# HỆ THỐNG THIẾT KẾ GIAO DIỆN CLIENT (GARAGE WORKSHOP)
## Bộ quy chuẩn Màu sắc (Đỏ – Trắng – Đen) & Nguyên tắc Thiết kế Giao diện

> **Mục đích tài liệu**: Định hình toàn bộ phong cách thị giác (Visual Identity), bảng mã màu chuẩn, quy tắc thành phần (UI Components) và ranh giới hệ thống cho tất cả các trang Client của Garage Workshop. Tài liệu này dùng làm kim chỉ nam để thiết kế và phát triển bất kỳ trang mới nào cho khách hàng mà không làm lệch nhận diện thương hiệu.

---

## 1. Triết lý Thiết kế (Design Philosophy)

* **Phong cách**: Thể thao, cơ khí cao cấp (High-Performance Automotive), sang trọng và dứt khoát.
* **Cảm hứng**: Ngôn ngữ thiết kế các thương hiệu xe thể thao và garage chăm sóc xe chuyên nghiệp (như Hà Thành Garage, Audi Sport, Ferrari).
* **Trọng tâm trải nghiệm**:
  - Tối giản, tập trung vào hành động chính (Đặt lịch 60s, tra cứu tiến độ, gọi hotline/Zalo).
  - Tương phản cao (High Contrast) giúp khách hàng đọc thông tin rõ ràng trong mọi điều kiện ánh sáng.
  - Phân tách rõ ràng giữa **Khách hàng (Client - Dark Automotive Red/White/Black)** và **Nội bộ (Admin/Staff - Light Forest Green)**.

---

## 2. Bảng mã màu chuẩn (Design Tokens)

Tất cả các trang thuộc khu vực Client (`/`, `/booking`, `/lookup`) áp dụng nghiêm ngặt bộ màu **Đỏ – Đen – Trắng**:

### 2.1. Nhóm màu Đỏ (Racing Red & Accents) - Màu chủ đạo và hành động

| Tên Token | Mã HEX | Mã RGBA | Vai trò sử dụng |
|---|---|---|---|
| `--color-red-primary` | `#e53935` | `rgb(229, 57, 53)` | Nút CTA chính (Đặt lịch ngay, Xác nhận), Logo icon, dải vát chéo chính, radio/checkbox đã chọn. |
| `--color-red-hover` | `#cf2a27` | `rgb(207, 42, 39)` | Trạng thái hover của nút bấm chính. |
| `--color-red-bright` | `#ff5252` | `rgb(255, 82, 82)` | Chữ tiêu đề nổi bật (TIẾP NHẬN NGAY), mã đặt lịch (Booking Code), số hotline nổi bật, badge trạng thái. |
| `--color-red-deep` | `#8b0000` | `rgb(139, 0, 0)` | Dải vát chéo phụ tạo chiều sâu (Maroon wedge). |
| `--color-red-glow` | — | `rgba(229, 57, 53, 0.4)` | Đổ bóng phát sáng (Neon Glow) cho nút CTA chính và slot thời gian được chọn. |
| `--color-red-tint` | — | `rgba(229, 57, 53, 0.12)` | Nền mờ cho badge, khung slot đã chọn, icon kiểm tra thành công. |

### 2.2. Nhóm màu Đen & Nền tối (Carbon & Obsidian Surface)

| Tên Token | Mã HEX | Mã RGBA | Vai trò sử dụng |
|---|---|---|---|
| `--color-black-deep` | `#0d0d0f` | `rgb(13, 13, 15)` | Màu nền toàn trang (`body`, `.public-shell`, `.home-poster-page`), nền Footer. |
| `--color-surface-card` | `#151518` | `rgb(21, 21, 24)` | Bề mặt khối thẻ (`.public-card`), khối poster điện ảnh (`.cinematic-poster`), khối form. |
| `--color-surface-item` | `#1a1a20` | `rgb(26, 26, 32)` | Bề mặt phần tử con (Choice card dịch vụ, ô slot giờ, khung tóm tắt). |
| `--color-surface-input` | `#1c1c22` | `rgb(28, 28, 34)` | Ô nhập liệu (`input`, `select`, `textarea`), thanh chuyển tab segmented. |
| `--color-surface-blur` | — | `rgba(13, 13, 15, 0.9)` | Nền thanh Header (`.public-header`) kết hợp hiệu ứng kính mờ `backdrop-filter: blur(14px)`. |

### 2.3. Nhóm màu Trắng & Xám kim loại (Typography & Borders)

| Tên Token | Mã HEX | Mã RGBA | Vai trò sử dụng |
|---|---|---|---|
| `--color-white-pure` | `#ffffff` | `rgb(255, 255, 255)` | Tiêu đề lớn (`h1`, `h2`), chữ trên nút đỏ, dải vát sáng (`.slant-white`), icon chính. |
| `--color-text-body` | `#e2e8e5` | `rgb(226, 232, 229)` | Nội dung mô tả, nhãn trường (`label`), tên dịch vụ, khung tóm tắt. |
| `--color-text-muted` | `#8c9691` | `rgb(140, 150, 145)` | Chữ phụ, hướng dẫn nhỏ (`small`), số chỗ còn lại, liên kết chưa kích hoạt. |
| `--color-border-card` | — | `rgba(255, 255, 255, 0.09)` | Đường viền thẻ card, đường phân cách khối. |
| `--color-border-input`| `#32323e` | `rgb(50, 50, 62)` | Đường viền ô nhập liệu khi ở trạng thái bình thường. |

### 2.4. Trạng thái Đặt lịch (Booking Status Badges)

* **CONFIRMED (Đã xác nhận)**: Nền `rgba(229, 57, 53, 0.15)`, chữ `#ff5252`, viền `1px solid rgba(229, 57, 53, 0.3)`.
* **CHECKED_IN (Đã tiếp nhận)**: Nền `rgba(255, 179, 0, 0.15)`, chữ `#ffb300`, viền `1px solid rgba(255, 179, 0, 0.3)`.
* **COMPLETED (Đã hoàn tất)**: Nền `rgba(76, 175, 80, 0.15)`, chữ `#81c784`, viền `1px solid rgba(76, 175, 80, 0.3)`.
* **CANCELLED / NO_SHOW (Hủy / Không đến)**: Nền `rgba(255, 255, 255, 0.06)`, chữ `#8c9691`, viền `1px solid rgba(255, 255, 255, 0.12)`.

---

## 3. Hệ thống Typography (Kiểu chữ)

* **Font Family**: `Inter, 'Segoe UI', -apple-system, sans-serif`.
* **Tiêu chuẩn phân cấp**:
  1. **Main Display Headline (Poster)**:
     - Dòng 1: Màu đỏ thể thao (`#ff5252`), in hoa, font-weight 900, text-shadow đỏ neon nhẹ.
     - Dòng 2: Màu trắng tuyết (`#ffffff`), in hoa, font-weight 900.
     - Size: `clamp(32px, 5vw, 54px)`.
  2. **Page Headline (Intro Header - `/booking`, `/lookup`)**:
     - Font-weight 850, màu `#ffffff`, size `clamp(28px, 4vw, 42px)`, `letter-spacing: -1.2px`.
  3. **Eyebrow Tag (Nhãn danh mục/chỉ báo)**:
     - In hoa, size 11px, font-weight 800, `letter-spacing: 2px`, màu đỏ `#ff5252`.
  4. **Section Title (`h2`)**:
     - Font-weight 800, size 18px - 20px, màu `#ffffff`.
  5. **Card Content & Labels**:
     - Font-weight 600 - 700, màu `#ffffff` (tiêu đề/giá trị chính) và `#8c9691` (nhãn chú thích).

---

## 4. Quy tắc Thành phần Giao diện (Component Standards)

### 4.1. Thanh điều hướng Client (`.public-header`)
* **Vị trí**: Quản lý tập trung tại `App.tsx` (`.client-app-root`), cố định `position: sticky; top: 0; z-index: 100; height: 72px; width: 100%`.
* **Đồng bộ hóa 100%**: Header tồn tại duy nhất một phiên bản ở gốc ứng dụng, không bị unmount hay giật chuyển layout (layout shift) khi người dùng bấm chuyển giữa các trang (`/`, `/booking`, `/lookup`).
* **Khung chứa**: Lưới `1280px` (`max-width: 1280px; margin: 0 auto; padding: 0 32px;`), căn thẳng hàng tuyệt đối với nội dung của tất cả các trang con.
* **Nền**: `rgba(13, 13, 15, 0.88)` kết hợp `backdrop-filter: blur(14px)` và viền dưới tinh tế `1px solid rgba(255, 255, 255, 0.08)`.
* **Logo thương hiệu**: Khối vuông 36x36px bo góc 9px, nền đỏ `#e53935`, icon `🛠` trắng; chữ `GARAGE` trắng và `WORKSHOP` đỏ.
* **Nút chuyển trang (`.public-nav-item`)**:
  - Trạng thái thường: Nền trong suốt, chữ xám nhạt `#c5cec9`, hover sáng trắng `#ffffff`.
  - Trạng thái Active: Viên thuốc màu đỏ `#e53935`, chữ trắng, đổ bóng `0 2px 10px rgba(229, 57, 53, 0.4)`.
* **Hotline badge**: Viên thuốc đỏ mờ `rgba(229, 57, 53, 0.12)`, viền `rgba(229, 57, 53, 0.35)`, chấm đỏ phát sáng xung nhịp, số điện thoại `#ff5252`.

### 4.2. Poster Điện ảnh Trang chủ (Full-Bleed Cinematic Hero)
* **Phong cách**: Tràn viền vô cực (Edge-to-edge / Full bleed), không có padding, margin ngoài hay khung bo góc bao quanh, để bức ảnh xưởng độ xe và siêu xe thể thao hòa làm một với không gian màn hình.
* **Chiều cao**: `min-height: calc(100vh - 72px); width: 100%`.
* **Hình nền**: `url('/workshop-poster-bg.png') center right / cover no-repeat;` (Siêu xe màu đen bóng bên phải, cầu nâng và xưởng cơ khí bên trái).
* **Lớp phủ gradient**: Gradient tối nhẹ từ trái sang phải (`linear-gradient(90deg, rgba(10,10,13,0.94) 0%, rgba(10,10,13,0.78) 32%, rgba(10,10,13,0.25) 58%, rgba(10,10,13,0) 100%)`) giúp làm nổi bật chữ mà hoàn toàn không che lấp chi tiết đèn LED và thân xe bên phải.
* **Nội dung tối giản**: Căn theo lưới chuẩn 1280px bên trái, gồm badge `🛠 GARAGE WORKSHOP`, slogan lớn `TIẾP NHẬN NGAY - KHÔNG CHỜ ĐỢI`, và 2 nút hành động `[ 📅 ĐẶT LỊCH NGAY ↗ ]`, `[ 🔍 TRA CỨU TIẾN ĐỘ ]`. Không chứa text thừa hay thanh hotline rườm rà.

### 4.2. Khối thẻ nội dung (`.public-card`)
* Bo góc: `18px`.
* Nền: Obsidian tối `#151518`.
* Viền: `1px solid rgba(255, 255, 255, 0.09)`.
* Đổ bóng: `0 20px 50px rgba(0, 0, 0, 0.6)`.

### 4.3. Ô nhập liệu & Dropdown
* Nền: `#1c1c22`, viền `#32323e`, bo góc `9px`, chữ `#ffffff`.
* Trạng thái Focus:
  - Viền đỏ: `border-color: #e53935`.
  - Vòng sáng ngoài: `outline: 2px solid #e53935; box-shadow: 0 0 12px rgba(229, 57, 53, 0.25)`.

### 4.4. Thẻ dịch vụ & Thẻ khung giờ (`.choice-card` & `.slot-choice`)
* Nền bình thường: `#1a1a20`, viền `#2d2d38`.
* Trạng thái đã chọn (Selected):
  - Nền đỏ sẫm mờ: `rgba(229, 57, 53, 0.14)`.
  - Viền đỏ tươi: `border-color: #e53935`.
  - Đổ bóng phát sáng: `box-shadow: 0 0 16px rgba(229, 57, 53, 0.3)`.
  - Checkbox / Radio: `accent-color: #e53935`.

### 4.5. Nút bấm hành động (Buttons)
* **Nút bấm chính (Primary CTA)**:
  - Nền đỏ `#e53935`, chữ trắng `#ffffff`, bo góc `9px`, font-weight 750.
  - Đổ bóng: `box-shadow: 0 4px 16px rgba(229, 57, 53, 0.38)`.
  - Hover: Nền đỏ sậm `#cf2a27`, bóng `0 6px 22px rgba(229, 57, 53, 0.55)`.
* **Nút viền (Secondary Outline)**:
  - Nền trong suốt, viền `1px solid rgba(255, 255, 255, 0.25)`, chữ trắng.
  - Hover: Nền `rgba(255, 255, 255, 0.08)`, viền trắng thuần `#ffffff`.

### 4.6. Chân trang (Footer Policy)
* **Quy chuẩn tối giản**: Lược bỏ hoàn toàn chân trang (footer) trên toàn bộ hệ thống Client (`/`, `/booking`, `/lookup`) theo yêu cầu thiết kế tối giản tối đa (Ultra-Minimalist).
* Giao diện không mang các khối liên kết cồng kềnh dưới đáy trang, giúp người dùng tập trung 100% vào thao tác chính (đặt lịch, tra cứu kết quả). Thông tin liên hệ chính thống (Hotline, Zalo) đã được tích hợp trực tiếp trên Header và Cặp icon nổi tại Trang chủ.

### 4.7. Cặp Icon nổi liên hệ nhanh (Bottom-Right Floating Buttons)
* **Phạm vi hiển thị**: **Chỉ hiển thị độc quyền tại Trang chủ (`/`)**. Tuyệt đối không hiển thị tại các trang chức năng `/booking` và `/lookup` để giữ không gian nhập liệu thoáng đãng, không che khuất nút gửi biểu mẫu hay bảng kết quả.
* Ghim cố định ở vị trí góc dưới bên phải: `right: 24px; bottom: 24px; z-index: 999`.
* Gồm 2 nút tròn đường kính 52px:
  1. **Nút Zalo** (phía trên): Nền xanh Zalo `#0088ff`, chữ trắng `"Zalo"`, bóng xanh.
  2. **Nút Hotline** (phía dưới): Nền đỏ thể thao `#e53935`, icon điện thoại trắng `📞`, bóng đỏ.

---

## 5. Ranh giới hệ thống: Client vs Admin (Strict Isolation)

> [!IMPORTANT]
> **Quy tắc bất di bất dịch về ranh giới CSS:**
> 1. Toàn bộ thiết kế **Đỏ – Đen – Trắng** này **CHỈ** được áp dụng cho phạm vi Client, scoped dưới các selector:
>    - `.home-poster-page`
>    - `.public-shell`
>    - `.public-header`
>    - `.public-footer`
>    - `.floating-contact-group`
> 2. Các trang quản trị và điều hành nhân viên (**Admin & Staff Dashboard**):
>    - Giữ nguyên 100% màu sắc Forest Green truyền thống (`#146b50`, `#133d30`, `#eef8f2`, `#e2eae5`).
>    - Tuyệt đối không để class hoặc style màu đỏ/đen của Client tràn vào `.layout`, `.admin-header`, `.intake-*`, `.repair-*`, `.create-form`, hay trang đăng nhập `.login-shell`.

---

## 6. Mẫu code CSS chuẩn cho một Trang Client mới

Khi tạo một trang mới cho khách hàng (ví dụ: Trang chi tiết dịch vụ, trang giới thiệu, trang tin tức):

```html
<main class="public-shell">
  <!-- 1. Header công khai với menu Red/Black/White được quản lý tự động tại App.tsx -->

  <!-- 2. Phần giới thiệu tiêu đề chuẩn -->
  <section class="public-intro">
    <p class="eyebrow">DANH MỤC DỊCH VỤ</p>
    <h1>Bảo dưỡng & Phục hồi Động cơ</h1>
    <p class="muted">Cam kết phụ tùng chính hãng và thiết bị chuẩn đoán chuyên dụng.</p>
  </section>

  <!-- 3. Khối thẻ card chứa nội dung -->
  <section class="public-card">
    <h2>Nội dung chi tiết</h2>
    <!-- Bảng hoặc Form kế thừa màu input/select và button đỏ tự động -->
    <button type="button">Hành động chính</button>
    <button type="button" class="outline">Hành động phụ</button>
  </section>

  <!-- Lưu ý: Không thêm chân trang footer, giữ giao diện tối giản tối đa -->
</main>
```
