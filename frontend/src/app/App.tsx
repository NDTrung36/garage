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
import { PublicHeader } from './PublicHeader';
import { FloatingContact } from './FloatingContact';
import './app.css';
import '../features/inventory/inventory.css';

type UserRow = GarageUser & { active: boolean; authVersion: number };
type UserPage = { items: UserRow[]; page: number; size: number; total: number };

export function App() {
  const [user, setUser] = useState<GarageUser | null>(null);
  const [loading, setLoading] = useState(() => !isPublicPath(location.pathname));
  const [error, setError] = useState('');
  const [loadError, setLoadError] = useState('');
  const [path, setPath] = useState(location.pathname);
  const [navOpen, setNavOpen] = useState(false);
  const menuBtnRef = useRef<HTMLButtonElement>(null);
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
      setUser(null);
      setLoading(false);
      return;
    }
    const controller = new AbortController();
    const { signal } = controller;
    setLoading(true);
    api<GarageUser>('/auth/me', { signal })
      .then((current) => { if (!signal.aborted) setUser(current); })
      .catch((cause: unknown) => {
        if (signal.aborted) return;
        if (cause instanceof ApiError && cause.status === 401) setUser(null);
        else setLoadError('Không kết nối được máy chủ. Vui lòng tải lại trang.');
      })
      .finally(() => { if (!signal.aborted) setLoading(false); });
    return () => controller.abort();
  }, [path]);

  useEffect(() => {
    const onPop = () => setPath(location.pathname);
    const onUnauthorized = () => setUser(null);
    addEventListener('popstate', onPop);
    addEventListener('garage:unauthorized', onUnauthorized);
    return () => { removeEventListener('popstate', onPop); removeEventListener('garage:unauthorized', onUnauthorized); };
  }, []);
  async function login(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault(); setError('');
    const data = new FormData(e.currentTarget);
    try {
      await getCsrf();
      const result = await api<GarageUser>('/auth/login', {
        method: 'POST',
        body: JSON.stringify({ username: data.get('username'), password: data.get('password') }),
      });
      setUser(result);
      if (isPublicPath(path) || (result.role !== 'ADMIN' && path.startsWith('/admin'))) {
        navigate('/staff');
      } else if (result.role === 'ADMIN' && path === '/staff') {
        navigate('/admin/reports');
      }
    }
    catch (err) {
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
    navigate('/staff');
  }
  function navigate(next: string) { setNavOpen(false); history.pushState({}, '', next); setPath(next); }
  if (isPublicPath(path)) {
    return (
      <div className="client-app-root">
        <PublicHeader currentPath={path} onNavigate={navigate} />
        {path === '/booking' ? <BookingPage onNavigate={navigate} /> :
         path === '/lookup' ? <LookupPage onNavigate={navigate} /> :
         <HomePage onNavigate={navigate} />}
        {path === '/' && <FloatingContact />}
      </div>
    );
  }
  if (loading) return <main className="shell">Đang kiểm tra phiên đăng nhập…</main>;
  if(loadError) return <main className="shell"><p className="error">{loadError}</p><button onClick={()=>location.reload()}>Thử lại</button></main>;
  if (!user) return <main className="login-shell"><form className="card login" onSubmit={login}><p className="eyebrow">GARAGE • QUẢN TRỊ</p><h1>Đăng nhập</h1><p className="muted">Dành cho nhân viên và quản trị viên garage.</p><label>Tên đăng nhập<input name="username" autoComplete="username" required minLength={3} /></label><label>Mật khẩu<input name="password" type="password" autoComplete="current-password" required /></label>{error && <p className="error">{error}</p>}<button>Đăng nhập</button></form></main>;
  const adminPartsPath = path === '/admin/parts';
  const staffPartsPath = path === '/staff/parts';
  const stockPath = path === '/staff/stock-movements';
  const usersPath = path.startsWith('/admin/users');
  const schedulePath = path === '/admin/schedule';
  const reportsPath = path === '/admin/reports' || (path === '/staff' && user?.role === 'ADMIN');
  const repairsPath = path === '/staff/repair-orders';
  const invoicesPath = path === '/staff/invoices';
  const bookingsPath = path === '/staff/bookings';
  const walkInsPath = path === '/staff/walk-ins';
  const repairId = path.match(/^\/staff\/repair-orders\/([1-9]\d*)$/)?.[1];
  const invoiceId = path.match(/^\/staff\/invoices\/([1-9]\d*)$/)?.[1];
  return <div className="layout"><aside data-open={navOpen ? 'true' : 'false'}><div className="aside-topbar"><div className="brand">GARAGE<span>WORKSHOP</span></div><button ref={menuBtnRef} type="button" className="aside-menu-toggle" aria-expanded={navOpen} aria-controls="staff-nav-panel" onClick={() => setNavOpen((open) => !open)}><svg aria-hidden="true" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">{navOpen ? <><path d="M6 6l12 12" /><path d="M18 6L6 18" /></> : <><path d="M4 7h16" /><path d="M4 12h16" /><path d="M4 17h16" /></>}</svg><span>{navOpen ? 'Đóng' : 'Menu'}</span></button></div><div id="staff-nav-panel" className="aside-panel"><nav className="aside-nav" aria-label="Điều hướng quản trị"><button className="nav" aria-current={(user.role === 'ADMIN' ? reportsPath : path === '/staff') ? 'page' : undefined} onClick={() => navigate(user.role === 'ADMIN' ? '/admin/reports' : '/staff')}>Dashboard</button><button className="nav" aria-current={bookingsPath ? 'page' : undefined} onClick={() => navigate('/staff/bookings')}>Lịch tiếp nhận xe</button><button className="nav" aria-current={walkInsPath ? 'page' : undefined} onClick={() => navigate('/staff/walk-ins')}>Tiếp nhận tại gara</button><button className="nav" aria-current={staffPartsPath || adminPartsPath ? 'page' : undefined} onClick={() => navigate(user.role === 'ADMIN' ? '/admin/parts' : '/staff/parts')}>Phụ tùng & tồn kho</button><button className="nav" aria-current={stockPath ? 'page' : undefined} onClick={() => navigate('/staff/stock-movements')}>Lịch sử kho</button><button className="nav" aria-current={repairsPath || Boolean(repairId) ? 'page' : undefined} onClick={() => navigate('/staff/repair-orders')}>Phiếu sửa chữa</button><button className="nav" aria-current={invoicesPath || Boolean(invoiceId) ? 'page' : undefined} onClick={() => navigate('/staff/invoices')}>Hóa đơn</button>{user.role === 'ADMIN' && <><button className="nav" aria-current={schedulePath ? 'page' : undefined} onClick={() => navigate('/admin/schedule')}>Lịch garage</button><button className="nav" aria-current={usersPath ? 'page' : undefined} onClick={() => navigate('/admin/users')}>Tài khoản nhân viên</button></>}</nav><div className="profile"><b>{user.displayName}</b><small>{user.role === 'ADMIN' ? 'Quản trị viên' : 'Nhân viên'}</small><button className="outline" onClick={() => void logout()}>Đăng xuất</button></div></div></aside><main className="content">{reportsPath && user.role === 'ADMIN' ? <AdminReportsPage /> : reportsPath ? <section className="inventory-access-denied"><p className="eyebrow">KHÔNG ĐỦ QUYỀN</p><h1>Trang này dành cho quản trị viên</h1><p className="muted">Bạn không có quyền xem báo cáo quản trị.</p><button onClick={() => navigate('/staff')}>Về trang tổng quan</button></section> : schedulePath && user.role === 'ADMIN' ? <SchedulePage /> : schedulePath ? <section className="inventory-access-denied"><p className="eyebrow">KHÔNG ĐỦ QUYỀN</p><h1>Trang này dành cho quản trị viên</h1><p className="muted">Bạn không có quyền thay đổi cấu hình lịch garage.</p><button onClick={() => navigate('/staff')}>Về trang tổng quan</button></section> : usersPath && user.role === 'ADMIN' ? <UsersPage /> : adminPartsPath && user.role === 'ADMIN' ? <PartsPage admin /> : (adminPartsPath && user.role !== 'ADMIN') ? <section className="inventory-access-denied"><p className="eyebrow">KHÔNG ĐỦ QUYỀN</p><h1>Trang này dành cho quản trị viên</h1><p className="muted">Bạn có thể xem danh mục và tồn kho tại trang phụ tùng.</p><button onClick={() => navigate('/staff/parts')}>Mở phụ tùng và tồn kho</button></section> : staffPartsPath ? <PartsPage admin={false} /> : stockPath ? <StockMovementsPage user={user} /> : bookingsPath ? <IntakePage key={user.id} userId={user.id} onNavigate={navigate} /> : walkInsPath ? <WalkInForm key={user.id} userId={user.id} onNavigate={navigate} /> : repairsPath ? <RepairOrdersPage onNavigate={navigate} /> : repairId ? <RepairOrderDetailPage key={`${user.id}:${repairId}`} id={repairId} user={user} onNavigate={navigate} /> : invoicesPath ? <InvoicesPage onNavigate={navigate} /> : invoiceId ? <InvoicePage key={`${user.id}:${invoiceId}`} id={invoiceId} user={user} onNavigate={navigate} /> : <section><p className="eyebrow">KHÔNG GIAN LÀM VIỆC</p><h1>Xin chào, {user.displayName}</h1><p className="muted">Chọn Lịch tiếp nhận xe để xem lịch hẹn hoặc Tiếp nhận tại gara để tạo phiếu cho khách đến trực tiếp.</p></section>}</main></div>;
}

function isPublicPath(path: string) { return path === '/' || path === '/booking' || path === '/lookup'; }

function UsersPage() {
  const [page, setPage] = useState<UserPage | null>(null); const [pageIndex, setPageIndex] = useState(0); const [message, setMessage] = useState(''); const [resetUser,setResetUser]=useState<UserRow|null>(null); const [busy, setBusy] = useState(false);
  const refresh = () => api<UserPage>(`/admin/users?page=${pageIndex}&size=20`).then(setPage).catch(e => setMessage(String(e)));
  useEffect(() => { void refresh(); }, [pageIndex]);
  async function create(e: React.FormEvent<HTMLFormElement>) { e.preventDefault(); if (busy) return; const form=e.currentTarget; const d=new FormData(form); setBusy(true); try { await api('/admin/users',{method:'POST',body:JSON.stringify({username:d.get('username'),displayName:d.get('displayName'),role:d.get('role'),password:d.get('password')})}); form.reset();setMessage('Đã tạo tài khoản.');await refresh(); } catch(e) {setMessage(e instanceof Error?e.message:'Không tạo được tài khoản.');} finally { setBusy(false); } }
  async function change(u: UserRow, changes: {displayName?:string; role?:GarageUser['role']; active?:boolean}) { if (busy) return; setBusy(true); try { await api(`/admin/users/${u.id}`,{method:'PATCH',body:JSON.stringify({...changes,expectedAuthVersion:u.authVersion})});setMessage('Đã cập nhật tài khoản.');await refresh();} catch(e) {if(e instanceof ApiError&&e.status===409&&e.code==='STALE_AUTH_VERSION'){setMessage('Tài khoản đã được thay đổi. Đang tải dữ liệu mới.');await refresh();}else setMessage(e instanceof Error?e.message:'Cập nhật thất bại.');} finally { setBusy(false); } }
  async function reset(e: React.FormEvent<HTMLFormElement>) { e.preventDefault(); if(!resetUser || busy)return; const password=new FormData(e.currentTarget).get('password') as string; setBusy(true); try { await api(`/admin/users/${resetUser.id}/reset-password`,{method:'POST',body:JSON.stringify({password,expectedAuthVersion:resetUser.authVersion})});setMessage('Đã đặt lại mật khẩu.');setResetUser(null);await refresh();} catch(e) {if(e instanceof ApiError&&e.status===409&&e.code==='STALE_AUTH_VERSION'){setMessage('Tài khoản đã được thay đổi. Đang tải dữ liệu mới.');setResetUser(null);await refresh();}else setMessage(e instanceof Error?e.message:'Đặt lại mật khẩu thất bại.');} finally { setBusy(false); } }
  async function rename(u: UserRow) { if (busy) return; const displayName=prompt('Tên hiển thị',u.displayName);if(displayName===null)return;await change(u,{displayName}); }
  return <><section><p className="eyebrow">QUẢN TRỊ</p><h1>Tài khoản nhân viên</h1><p className="muted">Tạo tài khoản, phân quyền và thu hồi phiên đăng nhập.</p></section><form className="card create-form" onSubmit={create}><h2>Tạo tài khoản</h2><label>Tên đăng nhập<input name="username" required minLength={3} maxLength={100} disabled={busy}/></label><label>Tên hiển thị<input name="displayName" required maxLength={100} disabled={busy}/></label><label>Vai trò<select name="role" disabled={busy}><option value="STAFF">Nhân viên</option><option value="ADMIN">Quản trị viên</option></select></label><label>Mật khẩu ban đầu<input name="password" type="password" required minLength={6} maxLength={72} disabled={busy}/></label><button disabled={busy}>{busy ? 'Đang xử lý…' : 'Tạo tài khoản'}</button></form>{message&&<p className="notice">{message}</p>}<div className="card table-wrap"><table><thead><tr><th>Tài khoản</th><th>Vai trò</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>{page?.items.map(u=><tr key={u.id}><td><b>{u.displayName}</b><small>@{u.username}</small><button className="text-button" disabled={busy} onClick={()=>void rename(u)}>Sửa tên</button></td><td><select value={u.role} disabled={busy} onChange={e=>void change(u,{role:e.target.value as GarageUser['role']})}><option value="STAFF">Nhân viên</option><option value="ADMIN">Quản trị viên</option></select></td><td><button className="text-button" disabled={busy} onClick={()=>void change(u,{active:!u.active})}>{u.active?'Đang hoạt động':'Đã khóa'}</button></td><td><button className="outline" disabled={busy} onClick={()=>setResetUser(u)}>Đặt lại mật khẩu</button></td></tr>)}</tbody></table>{page?.items.length===0&&<p>Chưa có tài khoản.</p>}<div className="pager"><span>{page?.total ?? 0} tài khoản</span><button className="outline" disabled={busy || pageIndex===0} onClick={()=>setPageIndex(v=>v-1)}>Trước</button><button className="outline" disabled={busy || !page || (pageIndex+1)*page.size>=page.total} onClick={()=>setPageIndex(v=>v+1)}>Tiếp</button></div></div>{resetUser&&<div className="modal-backdrop"><form className="card reset-form" onSubmit={reset}><h2>Đặt lại mật khẩu</h2><p>{resetUser.displayName} · @{resetUser.username}</p><label>Mật khẩu mới<input name="password" type="password" minLength={6} maxLength={72} required autoComplete="new-password" autoFocus disabled={busy}/></label><div><button type="button" className="outline" disabled={busy} onClick={()=>setResetUser(null)}>Hủy</button><button type="submit" disabled={busy}>{busy ? 'Đang lưu…' : 'Lưu mật khẩu'}</button></div></form></div>}</>;
}
