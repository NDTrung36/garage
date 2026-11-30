import { expect, test, type Page } from '@playwright/test';

const date = '2031-01-06';
const nextDay = '2031-01-07';
const booking = {
  id: '7', code: 'BK-TEST-7', source: 'ONLINE', status: 'CONFIRMED', version: 0,
  slotId: '11', startsAt: `${date}T08:00:00+07:00`, endsAt: `${date}T09:00:00+07:00`,
  vehicleType: 'CAR', contactName: 'Khách thử', contactPhone: '0900000000', plate: 'TEST7',
  requestedServices: [], repairOrderId: null,
};

async function setup(page: Page) {
  let actor = '41';
  let status = 'CONFIRMED';
  let authenticated = true;
  const user = () => ({ id: actor, role: 'STAFF', username: 'staff', displayName: 'Nhân viên' });
  await page.route('**/api/auth/me', route => (
    authenticated ? route.fulfill({ json: user() }) : route.fulfill({ status: 401, json: { code: 'UNAUTHORIZED' } })
  ));
  await page.route('**/api/auth/csrf', route => route.fulfill({ json: { token: 'test', headerName: 'X-CSRF-TOKEN' } }));
  await page.route('**/api/auth/logout', route => {
    authenticated = false;
    return route.fulfill({ status: 204 });
  });
  await page.route('**/api/auth/login', route => {
    authenticated = true;
    return route.fulfill({ json: user() });
  });
  await page.route('**/api/staff/bookings?*', route => {
    const requested = new URL(route.request().url()).searchParams.get('status');
    const items = !requested || requested === status ? [{ ...booking, status }] : [];
    return route.fulfill({ json: { items, page: 0, totalElements: items.length, totalPages: items.length } });
  });
  await page.goto(`/staff/bookings?date=${date}&status=CONFIRMED`);
  return { setActor: (id: string) => { actor = id; }, setStatus: (next: string) => { status = next; } };
}

test('lỗi tải ngày mới không cho gửi khung giờ ngày cũ', async ({ page }) => {
  await page.clock.setFixedTime(new Date(`${date}T07:00:00+07:00`));
  await page.route('**/api/public/slots?*', route => {
    if (new URL(route.request().url()).searchParams.get('date') === nextDay) {
      return route.fulfill({ status: 503, json: { message: 'Không tải được ngày mới' } });
    }
    return route.fulfill({ json: [{ id: '12', startsAt: `${date}T10:00:00+07:00`, remainingCapacity: 1 }] });
  });
  await setup(page);
  await page.getByRole('button', { name: 'Đổi lịch', exact: true }).click();
  const confirm = page.getByRole('button', { name: 'Xác nhận đổi lịch' });
  await expect(confirm).toBeEnabled();
  await page.getByLabel('Ngày hẹn mới').fill(nextDay);
  await expect(page.getByRole('alert')).toHaveText('Không tải được ngày mới');
  await expect(confirm).toBeDisabled();
  await expect(page.getByLabel('Khung giờ mới')).toHaveValue('');
});

test('phục hồi lệnh hủy sau phản hồi hỏng, ngoài bộ lọc và đúng tài khoản', async ({ page }) => {
  const fixture = await setup(page);
  const attempts: unknown[] = [];
  await page.route('**/api/staff/bookings/7/cancel', route => {
    const request = route.request();
    attempts.push({ key: request.headers()['idempotency-key'], payload: request.postDataJSON() });
    fixture.setStatus('CANCELLED');
    return attempts.length === 1 ? route.fulfill({ status: 200, body: '{' }) : route.fulfill({ json: {
      bookingId: '7', bookingCode: booking.code, bookingVersion: 1, bookingStatus: 'CANCELLED',
      slotId: booking.slotId, startsAt: booking.startsAt, endsAt: booking.endsAt,
    } });
  });
  await page.getByRole('button', { name: 'Hủy lịch', exact: true }).click();
  await page.getByLabel('Lý do hủy').fill('Khách bận');
  await page.getByRole('button', { name: 'Xác nhận hủy lịch' }).click();
  await expect(page.getByRole('alert')).toContainText('Chưa rõ máy chủ');
  await page.getByRole('button', { name: 'Đăng xuất' }).click();
  const login = async (actor: string) => {
    fixture.setActor(actor);
    await page.getByLabel('Tên đăng nhập').fill('staff');
    await page.getByLabel('Mật khẩu').fill('password');
    await page.getByRole('button', { name: 'Đăng nhập' }).click();
    await expect(page.getByText('Không có lịch phù hợp', { exact: false })).toBeVisible();
  };
  await login('42');
  const recover = page.getByRole('button', { name: 'Đối soát BK-TEST-7 · Hủy lịch' });
  await expect(recover).toHaveCount(0);
  await page.getByRole('button', { name: 'Đăng xuất' }).click();
  await login('41');
  await page.reload();
  await recover.click();
  await expect(page.getByText('Lý do đã gửi: Khách bận')).toBeVisible();
  await page.getByRole('button', { name: 'Gửi lại cùng mã yêu cầu' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Lịch BK-TEST-7 đã hủy lịch' })).toBeVisible();
  expect(attempts).toHaveLength(2);
  expect(attempts[0]).toEqual(attempts[1]);
  await expect(recover).toHaveCount(0);
});

test('nút không đến xuất hiện qua giờ kết thúc và cập nhật trạng thái', async ({ page }) => {
  await page.clock.install({ time: new Date(`${date}T08:59:59+07:00`) });
  await page.clock.pauseAt(new Date(`${date}T08:59:59.500+07:00`));
  const fixture = await setup(page);
  await page.route('**/api/staff/bookings/7/no-show', route => {
    expect(route.request().postDataJSON()).toEqual({ expectedVersion: 0 });
    expect(route.request().headers()['idempotency-key']).toBeTruthy();
    fixture.setStatus('NO_SHOW');
    return route.fulfill({ json: {
      bookingId: '7', bookingCode: booking.code, bookingVersion: 1, bookingStatus: 'NO_SHOW',
      slotId: booking.slotId, startsAt: booking.startsAt, endsAt: booking.endsAt,
    } });
  });
  const row = page.getByRole('row').filter({ hasText: booking.code });
  await expect(row).toBeVisible();
  const action = row.getByRole('button', { name: 'Không đến', exact: true });
  await expect(action).toHaveCount(0);
  await page.clock.runFor(501);
  await action.click();
  await page.getByRole('button', { name: 'Đánh dấu không đến' }).click();
  await expect(row).toHaveCount(0);
  await page.getByLabel('Trạng thái').selectOption('NO_SHOW');
  await expect(row.getByText('Không đến', { exact: true })).toBeVisible();
});
