import type { FC } from 'react';

export const FloatingContact: FC = () => {
  return (
    <aside className="floating-contact-group" aria-label="Kênh liên hệ nhanh">
      {/* Nút Zalo nổi */}
      <a
        href="https://zalo.me/0365000343"
        target="_blank"
        rel="noopener noreferrer"
        className="floating-btn floating-zalo"
        title="Chat Zalo: 0365000343"
        aria-label="Nhắn tin qua Zalo 0365000343"
      >
        <div className="floating-pulse-ring zalo-ring" aria-hidden="true" />
        <span className="floating-zalo-label">Zalo</span>
      </a>

      {/* Nút Hotline / Gọi điện nổi */}
      <a
        href="tel:0365000343"
        className="floating-btn floating-phone"
        title="Gọi ngay: 0365000343"
        aria-label="Gọi hotline 0365000343"
      >
        <div className="floating-pulse-ring phone-ring" aria-hidden="true" />
        <svg
          className="floating-phone-icon"
          viewBox="0 0 24 24"
          width="24"
          height="24"
          fill="currentColor"
          aria-hidden="true"
        >
          <path d="M6.62 10.79a15.053 15.053 0 006.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z" />
        </svg>
      </a>
    </aside>
  );
};
