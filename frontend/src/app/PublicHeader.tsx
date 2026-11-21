import type { FC } from 'react';

type Props = {
  currentPath: string;
  onNavigate: (path: string) => void;
};

export const PublicHeader: FC<Props> = ({ currentPath, onNavigate }) => {
  return (
    <header className="public-header">
      <div className="public-header-inner">
        <div
          className="public-header-brand"
          onClick={() => onNavigate('/')}
          role="button"
          tabIndex={0}
          onKeyDown={(e) => { if (e.key === 'Enter') onNavigate('/'); }}
        >
          <div className="brand-logo-mark">🛠</div>
          <div className="brand-name-group">
            <span className="brand-title">GARAGE</span>
            <span className="brand-sub">WORKSHOP</span>
          </div>
        </div>

        <nav className="public-header-nav" aria-label="Điều hướng chính">
          <button
            type="button"
            className={`public-nav-item ${currentPath === '/' ? 'active' : ''}`}
            onClick={() => onNavigate('/')}
          >
            Trang chủ
          </button>
          <button
            type="button"
            className={`public-nav-item ${currentPath === '/booking' ? 'active' : ''}`}
            onClick={() => onNavigate('/booking')}
          >
            Đặt lịch sửa xe
          </button>
          <button
            type="button"
            className={`public-nav-item ${currentPath === '/lookup' ? 'active' : ''}`}
            onClick={() => onNavigate('/lookup')}
          >
            Tra cứu lịch hẹn
          </button>
        </nav>

        <div className="public-header-aside">
          <a
            href="https://zalo.me/0365000343"
            target="_blank"
            rel="noopener noreferrer"
            className="public-hotline-badge"
            title="Bấm để nhắn Zalo hoặc gọi 0365000343"
          >
            <span className="pulse-indicator" aria-hidden="true"></span>
            <span className="hotline-label">Hotline & Zalo: <b>0365000343</b></span>
          </a>
        </div>
      </div>
    </header>
  );
};
