import type { FC } from 'react';

type Props = {
  onNavigate: (path: string) => void;
};

export const HomePage: FC<Props> = ({ onNavigate }) => {
  return (
    <div className="home-page-container">
      <section className="home-cinematic-hero" aria-label="Garage Workshop">
        {/* Lớp phủ gradient mờ góc trái để chữ nổi bật trên nền xưởng mà không che xe thể thao bên phải */}
        <div className="hero-gradient-overlay" aria-hidden="true" />

        {/* Khối nội dung tối giản: Tên Garage, Slogan ngắn, Nút đặt lịch */}
        <div className="hero-content-wrapper">
          <div className="hero-brand-badge">
            <span className="hero-brand-icon">🛠</span>
            <span className="hero-brand-name">GARAGE <b>WORKSHOP</b></span>
          </div>

          <h1 className="hero-title">
            <span className="hero-title-red">TIẾP NHẬN NGAY</span>
            <span className="hero-title-white">KHÔNG CHỜ ĐỢI</span>
          </h1>

          <div className="hero-actions">
            <button
              type="button"
              className="hero-btn-primary"
              onClick={() => onNavigate('/booking')}
            >
              <span>📅</span>
              <span>ĐẶT LỊCH NGAY ↗</span>
            </button>
            <button
              type="button"
              className="hero-btn-secondary"
              onClick={() => onNavigate('/lookup')}
            >
              <span>🔍</span>
              <span>TRA CỨU TIẾN ĐỘ</span>
            </button>
          </div>
        </div>
      </section>
    </div>
  );
};
