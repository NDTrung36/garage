import { useEffect, useState } from 'react';
import { api, ApiError, type GarageUser } from '../../api/client';

type UserRow = GarageUser & { active: boolean; authVersion: number };
type UserPage = { items: UserRow[]; page: number; size: number; total: number };

export function UsersPage() {
  const [page, setPage] = useState<UserPage | null>(null);
  const [pageIndex, setPageIndex] = useState(0);
  const [message, setMessage] = useState('');
  const [resetUser, setResetUser] = useState<UserRow | null>(null);
  const [busy, setBusy] = useState(false);

  const refresh = () =>
    api<UserPage>(`/admin/users?page=${pageIndex}&size=20`)
      .then(setPage)
      .catch((e) => setMessage(String(e)));

  useEffect(() => {
    void refresh();
  }, [pageIndex]);

  async function create(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    const form = e.currentTarget;
    const d = new FormData(form);
    setBusy(true);
    try {
      await api('/admin/users', {
        method: 'POST',
        body: JSON.stringify({
          username: d.get('username'),
          displayName: d.get('displayName'),
          role: d.get('role'),
          password: d.get('password'),
        }),
      });
      form.reset();
      setMessage('Đã tạo tài khoản.');
      await refresh();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Không tạo được tài khoản.');
    } finally {
      setBusy(false);
    }
  }

  async function change(
    user: UserRow,
    changes: { displayName?: string; role?: GarageUser['role']; active?: boolean },
  ) {
    if (busy) return;
    setBusy(true);
    try {
      await api(`/admin/users/${user.id}`, {
        method: 'PATCH',
        body: JSON.stringify({ ...changes, expectedAuthVersion: user.authVersion }),
      });
      setMessage('Đã cập nhật tài khoản.');
      await refresh();
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.code === 'STALE_AUTH_VERSION') {
        setMessage('Tài khoản đã được thay đổi. Đang tải dữ liệu mới.');
        await refresh();
      } else {
        setMessage(err instanceof Error ? err.message : 'Cập nhật thất bại.');
      }
    } finally {
      setBusy(false);
    }
  }

  async function reset(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (!resetUser || busy) return;
    const password = new FormData(e.currentTarget).get('password') as string;
    setBusy(true);
    try {
      await api(`/admin/users/${resetUser.id}/reset-password`, {
        method: 'POST',
        body: JSON.stringify({ password, expectedAuthVersion: resetUser.authVersion }),
      });
      setMessage('Đã đặt lại mật khẩu.');
      setResetUser(null);
      await refresh();
    } catch (err) {
      if (err instanceof ApiError && err.status === 409 && err.code === 'STALE_AUTH_VERSION') {
        setMessage('Tài khoản đã được thay đổi. Đang tải dữ liệu mới.');
        setResetUser(null);
        await refresh();
      } else {
        setMessage(err instanceof Error ? err.message : 'Đặt lại mật khẩu thất bại.');
      }
    } finally {
      setBusy(false);
    }
  }

  async function rename(user: UserRow) {
    if (busy) return;
    const displayName = prompt('Tên hiển thị', user.displayName);
    if (displayName === null) return;
    await change(user, { displayName });
  }

  return (
    <>
      <section>
        <p className="eyebrow">QUẢN TRỊ</p>
        <h1>Tài khoản nhân viên</h1>
        <p className="muted">Tạo tài khoản, phân quyền và thu hồi phiên đăng nhập.</p>
      </section>

      <form className="card create-form" onSubmit={create}>
        <h2>Tạo tài khoản</h2>
        <label>
          Tên đăng nhập
          <input name="username" required minLength={3} maxLength={100} disabled={busy} />
        </label>
        <label>
          Tên hiển thị
          <input name="displayName" required maxLength={100} disabled={busy} />
        </label>
        <label>
          Vai trò
          <select name="role" disabled={busy}>
            <option value="STAFF">Nhân viên</option>
            <option value="ADMIN">Quản trị viên</option>
          </select>
        </label>
        <label>
          Mật khẩu ban đầu
          <input name="password" type="password" required minLength={6} maxLength={72} disabled={busy} />
        </label>
        <button disabled={busy}>{busy ? 'Đang xử lý…' : 'Tạo tài khoản'}</button>
      </form>

      {message && <p className="notice">{message}</p>}

      <div className="card table-wrap">
        <table>
          <thead>
            <tr>
              <th>Tài khoản</th>
              <th>Vai trò</th>
              <th>Trạng thái</th>
              <th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {page?.items.map((u) => (
              <tr key={u.id}>
                <td>
                  <b>{u.displayName}</b>
                  <small>@{u.username}</small>
                  <button className="text-button" disabled={busy} onClick={() => void rename(u)}>
                    Sửa tên
                  </button>
                </td>
                <td>
                  <select
                    value={u.role}
                    disabled={busy}
                    onChange={(e) => void change(u, { role: e.target.value as GarageUser['role'] })}
                  >
                    <option value="STAFF">Nhân viên</option>
                    <option value="ADMIN">Quản trị viên</option>
                  </select>
                </td>
                <td>
                  <button
                    className="text-button"
                    disabled={busy}
                    onClick={() => void change(u, { active: !u.active })}
                  >
                    {u.active ? 'Đang hoạt động' : 'Đã khóa'}
                  </button>
                </td>
                <td>
                  <button className="outline" disabled={busy} onClick={() => setResetUser(u)}>
                    Đặt lại mật khẩu
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
        {page?.items.length === 0 && <p>Chưa có tài khoản.</p>}
        <div className="pager">
          <span>{page?.total ?? 0} tài khoản</span>
          <button
            className="outline"
            disabled={busy || pageIndex === 0}
            onClick={() => setPageIndex((v) => v - 1)}
          >
            Trước
          </button>
          <button
            className="outline"
            disabled={busy || !page || (pageIndex + 1) * page.size >= page.total}
            onClick={() => setPageIndex((v) => v + 1)}
          >
            Tiếp
          </button>
        </div>
      </div>

      {resetUser && (
        <div className="modal-backdrop">
          <form className="card reset-form" onSubmit={reset}>
            <h2>Đặt lại mật khẩu</h2>
            <p>
              {resetUser.displayName} · @{resetUser.username}
            </p>
            <label>
              Mật khẩu mới
              <input
                name="password"
                type="password"
                minLength={6}
                maxLength={72}
                required
                autoComplete="new-password"
                autoFocus
                disabled={busy}
              />
            </label>
            <div>
              <button type="button" className="outline" disabled={busy} onClick={() => setResetUser(null)}>
                Hủy
              </button>
              <button type="submit" disabled={busy}>
                {busy ? 'Đang lưu…' : 'Lưu mật khẩu'}
              </button>
            </div>
          </form>
        </div>
      )}
    </>
  );
}
