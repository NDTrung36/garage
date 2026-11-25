import { test, expect } from '@playwright/test';

test.describe('Client Pages E2E Test Suite', () => {
  test.describe.configure({ mode: 'serial' });
  let createdBookingCode = '';
  const testPhone = `098${Math.floor(1000000 + Math.random() * 9000000)}`;
  const testPlate = `29A1-${Math.floor(100 + Math.random() * 900)}.${Math.floor(10 + Math.random() * 90)}`;

  function getBookingDate(daysAhead = 1) {
    const d = new Date(Date.now() + daysAhead * 86_400_000);
    return d.toLocaleDateString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' });
  }

  test('1. Homepage (/) - Layout, Navigation, Floating Contacts, and No Footer', async ({ page }) => {
    const consoleErrors: string[] = [];
    page.on('response', (res) => {
      if (res.status() >= 400) console.log(`[HTTP ${res.status()}] ${res.url()}`);
    });
    page.on('pageerror', (err) => consoleErrors.push(err.message));
    page.on('console', (msg) => {
      if (msg.type() === 'error') consoleErrors.push(msg.text());
    });

    await page.goto('/');

    // Verify Title & Brand
    await expect(page).toHaveTitle(/Garage/i);
    const brand = page.locator('.public-header-brand');
    await expect(brand).toBeVisible();
    await expect(brand.locator('.brand-title')).toContainText('GARAGE');
    await expect(brand.locator('.brand-sub')).toContainText('WORKSHOP');

    // Verify Header Navigation
    const homeNavItem = page.locator('.public-nav-item', { hasText: 'Trang chủ' });
    const bookingNavItem = page.locator('.public-nav-item', { hasText: 'Đặt lịch sửa xe' });
    const lookupNavItem = page.locator('.public-nav-item', { hasText: 'Tra cứu lịch hẹn' });

    await expect(homeNavItem).toHaveClass(/active/);
    await expect(bookingNavItem).toBeVisible();
    await expect(lookupNavItem).toBeVisible();

    // Verify Header Hotline Link
    const headerHotline = page.locator('.public-hotline-badge');
    await expect(headerHotline).toHaveAttribute('href', 'https://zalo.me/0365000343');
    await expect(headerHotline).toContainText('0365000343');

    // Verify Full-bleed Hero Content
    const hero = page.locator('.home-cinematic-hero');
    await expect(hero).toBeVisible();
    await expect(hero.locator('.hero-brand-badge')).toContainText('GARAGE WORKSHOP');
    await expect(hero.locator('h1')).toContainText('TIẾP NHẬN NGAY');
    await expect(hero.locator('h1')).toContainText('KHÔNG CHỜ ĐỢI');

    // Verify CTA Buttons on Homepage
    const bookCta = hero.locator('button', { hasText: 'ĐẶT LỊCH NGAY' });
    const lookupCta = hero.locator('button', { hasText: 'TRA CỨU TIẾN ĐỘ' });
    await expect(bookCta).toBeVisible();
    await expect(lookupCta).toBeVisible();

    // Verify Floating Contact Buttons exist ONLY on Homepage
    const floatingGroup = page.locator('.floating-contact-group');
    await expect(floatingGroup).toBeVisible();

    const zaloBtn = floatingGroup.locator('.floating-btn.floating-zalo');
    await expect(zaloBtn).toHaveAttribute('href', 'https://zalo.me/0365000343');
    await expect(zaloBtn).toHaveAttribute('target', '_blank');

    const phoneBtn = floatingGroup.locator('.floating-btn.floating-phone');
    await expect(phoneBtn).toHaveAttribute('href', 'tel:0365000343');

    // Verify NO Footer exists
    await expect(page.locator('.public-footer')).toHaveCount(0);
    await expect(page.locator('footer')).toHaveCount(0);

    // Verify Navigation via CTA
    await bookCta.click();
    await expect(page).toHaveURL(/\/booking/);

    expect(consoleErrors).toEqual([]);
  });

  test('2. Booking Page (/booking) - Availability, Selection, Submission & Success Screen', async ({ page, context }) => {
    const consoleErrors: string[] = [];
    page.on('response', (res) => {
      if (res.status() >= 400) console.log(`[HTTP ${res.status()}] ${res.url()}`);
    });
    page.on('pageerror', (err) => consoleErrors.push(err.message));
    page.on('console', (msg) => {
      if (msg.type() === 'error') consoleErrors.push(msg.text());
    });

    await context.grantPermissions(['clipboard-read', 'clipboard-write']);

    await page.goto('/booking');

    // Verify Header active link
    const bookingNavItem = page.locator('.public-nav-item', { hasText: 'Đặt lịch sửa xe' });
    await expect(bookingNavItem).toHaveClass(/active/);

    // Verify NO Floating Contacts on /booking
    await expect(page.locator('.floating-contact-group')).toHaveCount(0);

    // Verify NO Footer on /booking
    await expect(page.locator('.public-footer')).toHaveCount(0);
    await expect(page.locator('footer')).toHaveCount(0);

    // Select a date within booking window (tomorrow)
    const bookingDate = getBookingDate(1);
    await page.locator('input[type="date"]').fill(bookingDate);

    // Verify Services Loaded
    const serviceCheckbox = page.locator('.choice-card input[type="checkbox"]').first();
    await expect(serviceCheckbox).toBeVisible({ timeout: 5000 });
    await serviceCheckbox.check();

    // Verify Slot Options Loaded
    const slotRadio = page.locator('.slot-choice input[type="radio"]').first();
    await expect(slotRadio).toBeVisible({ timeout: 5000 });
    await slotRadio.check();

    // Fill in Contact & Vehicle Details
    await page.locator('input[name="fullName"]').fill('Nguyễn Văn E2E');
    await page.locator('input[name="phone"]').fill(testPhone);
    await page.locator('input[name="plateNumber"]').fill(testPlate);
    await page.locator('input[name="brand"]').fill('Honda');
    await page.locator('input[name="model"]').fill('AirBlade');
    await page.locator('textarea[name="note"]').fill('Kiểm tra E2E tự động');

    // Verify Submit button is enabled and submit
    const submitBtn = page.locator('button', { hasText: 'Xác nhận đặt lịch' });
    await expect(submitBtn).toBeEnabled();
    await submitBtn.click();

    // Verify Success Screen
    const successCard = page.locator('.success-card');
    await expect(successCard).toBeVisible({ timeout: 10000 });
    await expect(successCard.locator('.eyebrow')).toContainText('ĐẶT LỊCH THÀNH CÔNG');

    const codeElement = successCard.locator('.booking-code');
    await expect(codeElement).toBeVisible();
    createdBookingCode = (await codeElement.textContent())?.trim() ?? '';
    expect(createdBookingCode).toMatch(/^BK-[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{12}$/);

    // Verify Copy Button
    const copyBtn = successCard.locator('button', { hasText: 'Sao chép mã' });
    await expect(copyBtn).toBeVisible();
    await copyBtn.click();
    await expect(successCard.locator('button', { hasText: 'Đã sao chép mã' })).toBeVisible();

    // Click "Tra cứu lịch hẹn" button to navigate to /lookup
    const toLookupBtn = successCard.locator('button', { hasText: 'Tra cứu lịch hẹn' });
    await expect(toLookupBtn).toBeVisible();
    await toLookupBtn.click();
    await expect(page).toHaveURL(/\/lookup/);

    expect(consoleErrors).toEqual([]);
  });

  test('3. Lookup Page (/lookup) - Query by Booking Code & Phone Number', async ({ page }) => {
    const consoleErrors: string[] = [];
    page.on('response', (res) => {
      if (res.status() >= 400) console.log(`[HTTP ${res.status()}] ${res.url()}`);
    });
    page.on('pageerror', (err) => consoleErrors.push(err.message));
    page.on('console', (msg) => {
      if (msg.type() === 'error') consoleErrors.push(msg.text());
    });

    await page.goto('/lookup');

    // Verify Header active link
    const lookupNavItem = page.locator('.public-nav-item', { hasText: 'Tra cứu lịch hẹn' });
    await expect(lookupNavItem).toHaveClass(/active/);

    // Verify NO Floating Contacts on /lookup
    await expect(page.locator('.floating-contact-group')).toHaveCount(0);

    // Verify NO Footer on /lookup
    await expect(page.locator('.public-footer')).toHaveCount(0);
    await expect(page.locator('footer')).toHaveCount(0);

    // 3A. Lookup with non-existent code
    const codeInput = page.locator('input[name="bookingCode"]');
    await expect(codeInput).toBeVisible();
    await codeInput.fill('BK-999999999999');
    await page.locator('.lookup-form button:not([type="button"])').click();

    await expect(page.locator('.empty-state')).toContainText('Không tìm thấy lịch hẹn phù hợp');

    // 3B. Lookup with newly created booking code
    expect(createdBookingCode).toBeTruthy();
    await codeInput.fill(createdBookingCode);
    await page.locator('.lookup-form button:not([type="button"])').click();

    const bookingResult = page.locator('.booking-result');
    await expect(bookingResult).toBeVisible({ timeout: 5000 });
    await expect(bookingResult.locator('h3')).toContainText(createdBookingCode);
    await expect(bookingResult.locator('.status')).toContainText('Đã xác nhận');
    // Verify masked plate
    await expect(bookingResult.locator('dd', { hasText: '***' })).toBeVisible();

    // 3C. Lookup by phone number
    const phoneModeBtn = page.locator('.segmented button', { hasText: 'Số điện thoại' });
    await phoneModeBtn.click();
    await expect(phoneModeBtn).toHaveClass(/active/);

    const phoneInput = page.locator('input[name="phone"]');
    await expect(phoneInput).toBeVisible();
    await phoneInput.fill(testPhone);
    await page.locator('.lookup-form button:not([type="button"])').click();

    const phoneResults = page.locator('.booking-result');
    await expect(phoneResults.first()).toBeVisible({ timeout: 5000 });
    await expect(phoneResults.first().locator('h3')).toContainText(createdBookingCode);
    await expect(phoneResults.first().locator('.lookup-invoice-item')).toHaveCount(0);

    // 3D. Lookup customer with completed booking and invoice (AC-14)
    await phoneInput.fill('0900000001');
    await page.locator('.lookup-form button:not([type="button"])').click();

    const invoiceResult = page.locator('.booking-result').first();
    await expect(invoiceResult).toBeVisible({ timeout: 5000 });
    const invoiceItem = invoiceResult.locator('.lookup-invoice-item');
    await expect(invoiceItem).toBeVisible();
    await expect(invoiceItem.locator('dt')).toContainText('Hóa đơn thực tế');
    await expect(invoiceItem.locator('dd')).toContainText('₫');
    const invoiceBadge = invoiceItem.locator('.lookup-invoice-badge');
    await expect(invoiceBadge).toBeVisible();
    await expect(invoiceBadge).toHaveText(/Đã thanh toán|Chưa thanh toán/);

    expect(consoleErrors).toEqual([]);
  });

  test('4. Mobile Viewport (390x844) - No horizontal scroll overflow across client pages', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });

    for (const targetPath of ['/', '/booking', '/lookup']) {
      await page.goto(targetPath);
      const isOverflowing = await page.evaluate(() => {
        return document.documentElement.scrollWidth > document.documentElement.clientWidth;
      });
      expect(isOverflowing).toBe(false);
    }
  });
});
