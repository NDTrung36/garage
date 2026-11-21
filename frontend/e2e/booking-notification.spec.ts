import { expect, test } from '@playwright/test';

const startsAt = '2031-01-06T09:00:00+07:00';
const bookingResult = {
  bookingCode: 'BK-23456789ABCD', status: 'CONFIRMED', startsAt,
  endsAt: '2031-01-06T10:00:00+07:00', vehicleType: 'MOTORBIKE',
  services: [{ name: 'Thay dầu', referencePrice: 120000 }], referenceTotal: 120000,
};

async function prepareBooking(page: import('@playwright/test').Page, channels: string[] | null) {
  await page.route('**/api/public/booking-notification-channels', async route => {
    if (channels === null) return route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE' } });
    return route.fulfill({ json: { channels } });
  });
  await page.route('**/api/public/services*', route => route.fulfill({ json: [{
    id: '1', code: 'OIL', name: 'Thay dầu', description: null, vehicleType: 'MOTORBIKE', price: 120000,
  }] }));
  await page.route('**/api/public/slots*', route => route.fulfill({ json: [{
    id: '2', startsAt, endsAt: '2031-01-06T10:00:00+07:00', remainingCapacity: 1, closed: false,
  }] }));
  await page.goto('/booking');
  await page.getByRole('checkbox').check();
  await page.locator('input[name="slot"]').check();
  await page.getByLabel('Họ tên').fill('Nguyễn Văn An');
  await page.getByLabel('Số điện thoại').fill('0912345678');
  await page.getByLabel('Biển số xe').fill('59A1-12345');
}

test('khách chọn SMS và gửi đúng lựa chọn trong payload booking', async ({ page }) => {
  await prepareBooking(page, ['SMS', 'ZALO']);
  await expect(page.getByLabel('Không nhận tin')).toBeChecked();
  await page.getByLabel('SMS', { exact: true }).check();
  let requestBody: Record<string, unknown> | undefined;
  await page.route('**/api/public/bookings', async route => {
    requestBody = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: bookingResult });
  });

  await page.getByRole('button', { name: 'Xác nhận đặt lịch' }).click();

  await expect(page.getByRole('heading', { name: 'Mã đặt lịch của bạn' })).toBeVisible();
  expect(requestBody?.notificationChannel).toBe('SMS');
});

test('khách chọn Zalo và gửi đúng lựa chọn trong payload booking', async ({ page }) => {
  await prepareBooking(page, ['SMS', 'ZALO']);
  await page.getByLabel('Zalo', { exact: true }).check();
  let requestBody: Record<string, unknown> | undefined;
  await page.route('**/api/public/bookings', async route => {
    requestBody = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: bookingResult });
  });

  await page.getByRole('button', { name: 'Xác nhận đặt lịch' }).click();

  await expect(page.getByRole('heading', { name: 'Mã đặt lịch của bạn' })).toBeVisible();
  expect(requestBody?.notificationChannel).toBe('ZALO');
});

test('khi tải danh sách kênh thất bại, khách vẫn đặt được mà không nhận tin', async ({ page }) => {
  await prepareBooking(page, null);
  await expect(page.getByText('Nhận tin xác nhận')).toHaveCount(0);
  let requestBody: Record<string, unknown> | undefined;
  await page.route('**/api/public/bookings', async route => {
    requestBody = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: bookingResult });
  });

  await page.getByRole('button', { name: 'Xác nhận đặt lịch' }).click();

  await expect(page.getByRole('heading', { name: 'Mã đặt lịch của bạn' })).toBeVisible();
  expect(requestBody?.notificationChannel).toBeUndefined();
});

test('retry cùng lựa chọn giữ nguyên idempotency key và payload', async ({ page }) => {
  await prepareBooking(page, ['SMS']);
  await page.getByLabel('SMS', { exact: true }).check();
  const attempts: Array<{ key: string | undefined; body: Record<string, unknown> }> = [];
  let firstRequest = true;
  await page.route('**/api/public/bookings', async route => {
    attempts.push({ key: route.request().headers()['idempotency-key'], body: route.request().postDataJSON() });
    if (firstRequest) {
      firstRequest = false;
      await route.abort();
    } else {
      await route.fulfill({ status: 201, json: bookingResult });
    }
  });
  const submit = page.getByRole('button', { name: 'Xác nhận đặt lịch' });

  await submit.click();
  await expect(page.getByRole('alert')).toBeVisible();
  await submit.click();

  await expect(page.getByRole('heading', { name: 'Mã đặt lịch của bạn' })).toBeVisible();
  expect(attempts).toHaveLength(2);
  expect(attempts[1].key).toBe(attempts[0].key);
  expect(attempts[1].body).toEqual(attempts[0].body);
  expect(attempts[0].body.notificationChannel).toBe('SMS');
});

test('đổi lựa chọn kênh sau lỗi gửi sẽ dùng idempotency key mới', async ({ page }) => {
  await prepareBooking(page, ['SMS', 'ZALO']);
  await page.getByLabel('SMS', { exact: true }).check();
  const attempts: Array<{ key: string | undefined; body: Record<string, unknown> }> = [];
  let firstRequest = true;
  await page.route('**/api/public/bookings', async route => {
    attempts.push({ key: route.request().headers()['idempotency-key'], body: route.request().postDataJSON() });
    if (firstRequest) {
      firstRequest = false;
      await route.abort();
    } else {
      await route.fulfill({ status: 201, json: bookingResult });
    }
  });
  const submit = page.getByRole('button', { name: 'Xác nhận đặt lịch' });

  await submit.click();
  await expect(page.getByRole('alert')).toBeVisible();
  await page.getByLabel('Zalo', { exact: true }).check();
  await submit.click();

  await expect(page.getByRole('heading', { name: 'Mã đặt lịch của bạn' })).toBeVisible();
  expect(attempts).toHaveLength(2);
  expect(attempts[1].key).not.toBe(attempts[0].key);
  expect(attempts[0].body.notificationChannel).toBe('SMS');
  expect(attempts[1].body.notificationChannel).toBe('ZALO');
});
