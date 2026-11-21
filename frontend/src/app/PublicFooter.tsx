import type { FC } from 'react';

type Props = {
  onNavigate?: (path: string) => void;
};

export const PublicFooter: FC<Props> = ({ onNavigate }) => {
  return (
    <footer className="public-footer">
      <div className="public-footer-inner">
        <div className="footer-col footer-brand-col">
          <div className="footer-brand">
            <span className="footer-logo">🛠</span>
            <div className="footer-brand-title">
              <b>GARAGE</b>
              <span>WORKSHOP</span>
            </div>
          </div>
          <p className="footer-desc">
            Chăm sóc, bảo dưỡng & sửa chữa ô tô và xe máy chuyên nghiệp. Đặt lịch trước 60 giây, không chờ đợi, báo giá minh bạch.
          </p>
        </div>

        <div className="footer-col">
          <h4>Thông tin liên hệ & Hỗ trợ</h4>
          <ul className="footer-contact-list">
            <li>
              <span className="contact-label">Hotline & Zalo:</span>
              <div className="footer-contact-actions">
                <a
                  href="tel:0365000343"
                  className="footer-highlight-link"
                  title="Bấm để gọi điện thoại"
                >
                  📞 0365000343
                </a>
                <span className="contact-sep">·</span>
                <a
                  href="https://zalo.me/0365000343"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="footer-highlight-link"
                  title="Bấm để mở Zalo nhắn tin trực tiếp"
                >
                  Nhắn Zalo ↗
                </a>
              </div>
            </li>
            <li>
              <span className="contact-label">Facebook trao đổi:</span>
              <a
                href="https://www.facebook.com/nguyen.ang.trung.937662"
                target="_blank"
                rel="noopener noreferrer"
                className="footer-highlight-link fb-link"
                title="Mở Facebook cá nhân để nhắn tin trao đổi"
              >
                💬 facebook.com/nguyen.ang.trung.937662 ↗
              </a>
            </li>
            <li>
              <span className="contact-label">Giờ làm việc:</span>
              <span>08:00 – 18:00 (Tất cả các ngày trong tuần)</span>
            </li>
          </ul>
        </div>

        <div className="footer-col">
          <h4>Truy cập nhanh</h4>
          <ul className="footer-links-list">
            {onNavigate ? (
              <>
                <li>
                  <button type="button" className="footer-text-btn" onClick={() => onNavigate('/booking')}>
                    Đặt lịch sửa xe trực tuyến
                  </button>
                </li>
                <li>
                  <button type="button" className="footer-text-btn" onClick={() => onNavigate('/lookup')}>
                    Tra cứu lịch hẹn đã đặt
                  </button>
                </li>
              </>
            ) : null}
            <li>
              <span className="footer-note">✓ Không cần tạo tài khoản khi đặt lịch</span>
            </li>
            <li>
              <span className="footer-note">✓ Tiếp nhận đúng giờ hẹn, không phải chờ</span>
            </li>
          </ul>
        </div>
      </div>

      <div className="public-footer-bottom">
        <span>© 2026 Garage Workshop · Phục vụ ô tô và xe máy</span>
        <span>Cam kết phụ tùng chính hãng & Báo giá minh bạch</span>
      </div>
    </footer>
  );
};
