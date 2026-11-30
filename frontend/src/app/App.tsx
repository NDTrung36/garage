import { useEffect, useRef, useState } from 'react';
import { api, ApiError, getCsrf, type GarageUser } from '../api/client';
import { BookingPage } from '../features/booking/BookingPage';
import { HomePage } from '../features/home/HomePage';
import { IntakePage } from '../features/booking/IntakePage';
import { WalkInForm } from '../features/booking/WalkInForm';
import { LookupPage } from '../features/lookup/LookupPage';
import { PartsPage } from '../features/part/PartsPage';
import { StockMovementsPage } from '../features/inventory/StockMovementsPage';
import { RepairOrdersPage } from '../features/repair/RepairOrdersPage';
import { RepairOrderDetailPage } from '../features/repair/RepairOrderDetailPage';
import { InvoicesPage } from '../features/invoice/InvoicesPage';
import { InvoicePage } from '../features/invoice/InvoicePage';
import { SchedulePage } from '../features/schedule/SchedulePage';
import { AdminReportsPage } from '../features/reporting/AdminReportsPage';
import { UsersPage } from '../features/identity/UsersPage';
import { PublicHeader } from './PublicHeader';
import { FloatingContact } from './FloatingContact';
import './app.css';
import '../features/inventory/inventory.css';

export function App() {
  const [user, setUser] = useState<GarageUser | null>(null);
  const [loading, setLoading] = useState(() => !isPublicPath(location.pathname));
  const [error, setError] = useState('');
  const [loadError, setLoadError] = useState('');
  const [path, setPath] = useState(location.pathname);
  const [navOpen, setNavOpen] = useState(false);
  const menuBtnRef = useRef<HTMLButtonElement>(null);
  const skipNextAuthCheckRef = useRef(false);

  useEffect(() => {
    if (!navOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setNavOpen(false);
        menuBtnRef.current?.focus();
      }
    };
    addEventListener('keydown', onKeyDown);
    return () => removeEventListener('keydown', onKeyDown);
  }, [navOpen]);

  useEffect(() => {
    setLoadError('');
    if (isPublicPath(path)) {
      skipNextAuthCheckRef.current = false;
      setUser(null);
      setLoading(false);
      return;
    }
    if (skipNextAuthCheckRef.current) {
      skipNextAuthCheckRef.current = false;
      setUser(null);
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    const { signal } = controller;
    setLoading(true);
    api<GarageUser>('/auth/me', { signal })
      .then((current) => {
        if (!signal.aborted) setUser(current);
      })
      .catch((cause: unknown) => {
        if (signal.aborted) return;
        if (cause instanceof ApiError && cause.status === 401) setUser(null);
        else setLoadError('Không kết nối được máy chủ. Vui lòng tải lại trang.');
      })
      .finally(() => {
        if (!signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [path]);

  useEffect(() => {
    if (!user || path !== '/staff') return;
    const target = user.role === 'ADMIN' ? '/admin/reports' : '/staff/bookings';
    history.replaceState({}, '', target);
    setPath(target);
  }, [user, path]);

  useEffect(() => {
    const onPop = () => setPath(location.pathname);
    const onUnauthorized = () => setUser(null);
    addEventListener('popstate', onPop);
    addEventListener('garage:unauthorized', onUnauthorized);
    return () => {
      removeEventListener('popstate', onPop);
      removeEventListener('garage:unauthorized', onUnauthorized);
    };
  }, []);

  async function login(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setError('');
    const data = new FormData(e.currentTarget);
    try {
      await getCsrf();
      const result = await api<GarageUser>('/auth/login', {
        method: 'POST',
        body: JSON.stringify({ username: data.get('username'), password: data.get('password') }),
      });
      setUser(result);
      if (result.role === 'ADMIN') {
        if (isPublicPath(path) || path === '/staff') {
          navigate('/admin/reports');
        }
      } else if (isPublicPath(path) || path === '/staff' || path.startsWith('/admin')) {
        navigate('/staff/bookings');
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 429) {
        setError('Đăng nhập quá số lần cho phép. Vui lòng đợi 1 phút rồi thử lại.');
      } else {
        setError(err instanceof Error ? err.message : 'Không đăng nhập được.');
      }
    }
  }

  async function logout() {
    await getCsrf();
    await api('/auth/logout', { method: 'POST' });
    setUser(null);
    if (path !== '/staff') {
      skipNextAuthCheckRef.current = true;
      navigate('/staff');
    }
  }

  function navigate(next: string) {
    setNavOpen(false);
    history.pushState({}, '', next);
    setPath(next);
  }

  if (isPublicPath(path)) {
    return (
      <div className="client-app-root">
        <PublicHeader currentPath={path} onNavigate={navigate} />
        {path === '/booking' ? (
          <BookingPage onNavigate={navigate} />
        ) : path === '/lookup' ? (
          <LookupPage onNavigate={navigate} />
        ) : (
          <HomePage onNavigate={navigate} />
        )}
        {path === '/' && <FloatingContact />}
      </div>
    );
  }

  if (loading) return <main className="shell">Đang kiểm tra phiên đăng nhập…</main>;
  if (loadError) {
    return (
      <main className="shell">
        <p className="error">{loadError}</p>
        <button onClick={() => location.reload()}>Thử lại</button>
      </main>
    );
  }
  if (!user) {
    return (
      <main className="login-shell">
        <form className="card login" onSubmit={login}>
          <p className="eyebrow">GARAGE • QUẢN TRỊ</p>
          <h1>Đăng nhập</h1>
          <p className="muted">Dành cho nhân viên và quản trị viên garage.</p>
          <label>
            Tên đăng nhập
            <input name="username" autoComplete="username" required minLength={3} />
          </label>
          <label>
            Mật khẩu
            <input name="password" type="password" autoComplete="current-password" required />
          </label>
          {error && <p className="error">{error}</p>}
          <button>Đăng nhập</button>
        </form>
      </main>
    );
  }

  const isAdmin = user.role === 'ADMIN';
  const adminPartsPath = path === '/admin/parts';
  const staffPartsPath = path === '/staff/parts';
  const stockPath = path === '/staff/stock-movements';
  const usersPath = path.startsWith('/admin/users');
  const schedulePath = path === '/admin/schedule';
  const reportsPath = path === '/admin/reports';
  const repairsPath = path === '/staff/repair-orders';
  const invoicesPath = path === '/staff/invoices';
  const bookingsPath = path === '/staff/bookings';
  const walkInsPath = path === '/staff/walk-ins';
  const repairId = path.match(/^\/staff\/repair-orders\/([1-9]\d*)$/)?.[1];
  const invoiceId = path.match(/^\/staff\/invoices\/([1-9]\d*)$/)?.[1];

  function renderMainContent() {
    if (reportsPath) {
      return isAdmin ? (
        <AdminReportsPage />
      ) : (
        <AccessDenied
          message="Bạn không có quyền xem báo cáo quản trị."
          actionLabel="Về lịch tiếp nhận xe"
          onAction={() => navigate('/staff/bookings')}
        />
      );
    }
    if (schedulePath) {
      return isAdmin ? (
        <SchedulePage />
      ) : (
        <AccessDenied
          message="Bạn không có quyền thay đổi cấu hình lịch garage."
          actionLabel="Về lịch tiếp nhận xe"
          onAction={() => navigate('/staff/bookings')}
        />
      );
    }
    if (usersPath) {
      return isAdmin ? (
        <UsersPage />
      ) : (
        <AccessDenied
          message="Bạn không có quyền quản lý tài khoản nhân viên."
          actionLabel="Về lịch tiếp nhận xe"
          onAction={() => navigate('/staff/bookings')}
        />
      );
    }
    if (adminPartsPath) {
      return isAdmin ? (
        <PartsPage admin />
      ) : (
        <AccessDenied
          message="Bạn có thể xem danh mục và tồn kho tại trang phụ tùng."
          actionLabel="Mở phụ tùng và tồn kho"
          onAction={() => navigate('/staff/parts')}
        />
      );
    }
    if (staffPartsPath) return <PartsPage admin={false} />;
    if (stockPath) return <StockMovementsPage user={user!} />;
    if (bookingsPath) return <IntakePage key={user!.id} userId={user!.id} onNavigate={navigate} />;
    if (walkInsPath) return <WalkInForm key={user!.id} userId={user!.id} onNavigate={navigate} />;
    if (repairsPath) return <RepairOrdersPage onNavigate={navigate} />;
    if (repairId) {
      return <RepairOrderDetailPage key={`${user!.id}:${repairId}`} id={repairId} user={user!} onNavigate={navigate} />;
    }
    if (invoicesPath) return <InvoicesPage onNavigate={navigate} />;
    if (invoiceId) {
      return <InvoicePage key={`${user!.id}:${invoiceId}`} id={invoiceId} user={user!} onNavigate={navigate} />;
    }
    if (path === '/staff') return null;
    const fallbackPath = isAdmin ? '/admin/reports' : '/staff/bookings';
    const fallbackLabel = isAdmin ? 'Về báo cáo vận hành' : 'Về lịch tiếp nhận xe';
    return (
      <section className="inventory-access-denied">
        <p className="eyebrow">KHÔNG TÌM THẤY TRANG</p>
        <h1>Đường dẫn không tồn tại</h1>
        <p className="muted">Trang bạn truy cập không có trong hệ thống quản trị garage.</p>
        <button onClick={() => navigate(fallbackPath)}>{fallbackLabel}</button>
      </section>
    );
  }

  return (
    <div className="layout">
      <aside data-open={navOpen ? 'true' : 'false'}>
        <div className="aside-topbar">
          <div className="brand">
            GARAGE<span>WORKSHOP</span>
          </div>
          <button
            ref={menuBtnRef}
            type="button"
            className="aside-menu-toggle"
            aria-expanded={navOpen}
            aria-controls="staff-nav-panel"
            onClick={() => setNavOpen((open) => !open)}
          >
            <svg
              aria-hidden="true"
              width="18"
              height="18"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2.2"
              strokeLinecap="round"
            >
              {navOpen ? (
                <>
                  <path d="M6 6l12 12" />
                  <path d="M18 6L6 18" />
                </>
              ) : (
                <>
                  <path d="M4 7h16" />
                  <path d="M4 12h16" />
                  <path d="M4 17h16" />
                </>
              )}
            </svg>
            <span>{navOpen ? 'Đóng' : 'Menu'}</span>
          </button>
        </div>

        <div id="staff-nav-panel" className="aside-panel">
          <nav className="aside-nav" aria-label="Điều hướng quản trị">
            {isAdmin && (
              <button
                className="nav"
                aria-current={reportsPath ? 'page' : undefined}
                onClick={() => navigate('/admin/reports')}
              >
                Dashboard
              </button>
            )}
            <button
              className="nav"
              aria-current={bookingsPath ? 'page' : undefined}
              onClick={() => navigate('/staff/bookings')}
            >
              Lịch tiếp nhận xe
            </button>
            <button
              className="nav"
              aria-current={walkInsPath ? 'page' : undefined}
              onClick={() => navigate('/staff/walk-ins')}
            >
              Tiếp nhận tại gara
            </button>
            <button
              className="nav"
              aria-current={staffPartsPath || adminPartsPath ? 'page' : undefined}
              onClick={() => navigate(isAdmin ? '/admin/parts' : '/staff/parts')}
            >
              Phụ tùng &amp; tồn kho
            </button>
            <button
              className="nav"
              aria-current={stockPath ? 'page' : undefined}
              onClick={() => navigate('/staff/stock-movements')}
            >
              Lịch sử kho
            </button>
            <button
              className="nav"
              aria-current={repairsPath || Boolean(repairId) ? 'page' : undefined}
              onClick={() => navigate('/staff/repair-orders')}
            >
              Phiếu sửa chữa
            </button>
            <button
              className="nav"
              aria-current={invoicesPath || Boolean(invoiceId) ? 'page' : undefined}
              onClick={() => navigate('/staff/invoices')}
            >
              Hóa đơn
            </button>
            {isAdmin && (
              <>
                <button
                  className="nav"
                  aria-current={schedulePath ? 'page' : undefined}
                  onClick={() => navigate('/admin/schedule')}
                >
                  Lịch garage
                </button>
                <button
                  className="nav"
                  aria-current={usersPath ? 'page' : undefined}
                  onClick={() => navigate('/admin/users')}
                >
                  Tài khoản nhân viên
                </button>
              </>
            )}
          </nav>

          <div className="profile">
            <b>{user.displayName}</b>
            <small>{isAdmin ? 'Quản trị viên' : 'Nhân viên'}</small>
            <button className="outline" onClick={() => void logout()}>
              Đăng xuất
            </button>
          </div>
        </div>
      </aside>
      <main className="content">{renderMainContent()}</main>
    </div>
  );
}

function AccessDenied({
  message,
  actionLabel,
  onAction,
}: {
  message: string;
  actionLabel: string;
  onAction: () => void;
}) {
  return (
    <section className="inventory-access-denied">
      <p className="eyebrow">KHÔNG ĐỦ QUYỀN</p>
      <h1>Trang này dành cho quản trị viên</h1>
      <p className="muted">{message}</p>
      <button onClick={onAction}>{actionLabel}</button>
    </section>
  );
}

function isPublicPath(path: string) {
  return path === '/' || path === '/booking' || path === '/lookup';
}
