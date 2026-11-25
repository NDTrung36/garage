import { test, expect, type Page } from '@playwright/test';

test.describe.configure({ mode: 'serial' });

test.describe('Admin & Staff Comprehensive E2E Tests', () => {
  let page: Page;
  const consoleErrors: string[] = [];
  const uncaughtExceptions: string[] = [];

  test.beforeAll(async ({ browser }) => {
    page = await browser.newPage();
    page.on('pageerror', (err) => {
      uncaughtExceptions.push(err.message);
    });
    page.on('console', (msg) => {
      if (msg.type() === 'error') {
        consoleErrors.push(msg.text());
      }
    });
  });

  test.afterAll(async () => {
    await page.close();
  });

  test.beforeEach(() => {
    consoleErrors.length = 0;
    uncaughtExceptions.length = 0;
  });

  async function assertNoHeader() {
    const headerCount = await page.locator('header').count();
    expect(headerCount).toBe(0);
    const adminHeaderCount = await page.locator('.admin-header').count();
    expect(adminHeaderCount).toBe(0);
  }

  // --- Test 1: Login Shell & Bad Credentials ---
  test('1. Login Shell - Form display, Validation, Invalid Credentials error', async () => {
    await page.goto('/staff');

    // If somehow logged in, log out first
    const logoutBtn = page.locator('aside .profile button.outline', { hasText: 'Đăng xuất' });
    if (await logoutBtn.isVisible()) {
      await logoutBtn.click();
    }

    await expect(page.locator('.login-shell')).toBeVisible();
    await expect(page.locator('.login-shell .eyebrow')).toHaveText('GARAGE • QUẢN TRỊ');
    await expect(page.locator('.login-shell h1')).toHaveText('Đăng nhập');

    // Try invalid credentials (1 attempt)
    await page.locator('input[name="username"]').fill('invalid_user');
    await page.locator('input[name="password"]').fill('wrong_password');
    await page.locator('form.login button').click();

    const errorMsg = page.locator('.login-shell p.error');
    await expect(errorMsg).toBeVisible();
    await expect(errorMsg).toContainText('Thông tin đăng nhập không hợp lệ');

    await assertNoHeader();
    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 2: Admin Login & Dashboard (/admin/reports) ---
  test('2. Admin Login & Dashboard (/admin/reports) - Layout, KPIs, Filters, No Header', async () => {
    // Perform login as Admin
    await page.locator('input[name="username"]').fill('admin');
    await page.locator('input[name="password"]').fill('123456');
    await page.locator('form.login button', { hasText: 'Đăng nhập' }).click();

    // Verify Admin Profile in Aside
    const profile = page.locator('aside .profile');
    await expect(profile.locator('b')).toHaveText('Admin');
    await expect(profile.locator('small')).toHaveText('Quản trị viên');

    // Click Dashboard button or verify /admin/reports
    const dashboardNav = page.locator('aside button.nav', { hasText: 'Dashboard' });
    await dashboardNav.click();
    await expect(page).toHaveURL(/\/admin\/reports/);
    await assertNoHeader();

    // Verify Sidebar & Active state
    const sidebar = page.locator('aside');
    await expect(sidebar).toBeVisible();
    await expect(sidebar.locator('.brand')).toContainText('GARAGE');
    await expect(dashboardNav).toHaveAttribute('aria-current', 'page');

    // Verify Content Heading
    const heading = page.locator('.report-heading');
    await expect(heading).toBeVisible();
    await expect(heading.locator('h1')).toHaveText('Báo cáo vận hành');
    await expect(heading.locator('button')).toContainText('Xuất CSV');

    // Verify Filters & Presets
    const filtersForm = page.locator('.report-filters');
    await expect(filtersForm).toBeVisible();
    const preset7Days = filtersForm.locator('button', { hasText: '7 ngày qua' });
    await expect(preset7Days).toBeVisible();
    await preset7Days.click();

    const submitBtn = filtersForm.locator('button', { hasText: 'Xem báo cáo' });
    await submitBtn.click();

    // Verify KPI Cards
    const kpis = page.locator('.report-kpis');
    await expect(kpis).toBeVisible();
    await expect(kpis.locator('.report-kpi').first()).toContainText('Lượt đặt và tiếp nhận');

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 3: Admin Garage Schedule Management (/admin/schedule) ---
  test('3. Admin Schedule Management (/admin/schedule) - Settings, Working hours, Slots, No Header', async () => {
    const scheduleNav = page.locator('aside button.nav', { hasText: 'Lịch garage' });
    await scheduleNav.click();
    await expect(page).toHaveURL(/\/admin\/schedule/);
    await expect(scheduleNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading
    const heading = page.locator('.schedule-heading');
    await expect(heading).toBeVisible();
    await expect(heading.locator('h1')).toHaveText('Quản lý lịch garage');
    await expect(heading.locator('button')).toHaveText('Sinh lịch ngay');

    // Verify Settings Form
    const settingsForm = page.locator('form.schedule-card');
    await expect(settingsForm).toBeVisible();
    await expect(settingsForm.locator('label', { hasText: 'Thời lượng khung giờ' })).toBeVisible();
    await expect(settingsForm.locator('label', { hasText: 'Sức chứa ô tô' })).toBeVisible();
    await expect(settingsForm.locator('label', { hasText: 'Sức chứa xe máy' })).toBeVisible();

    // Verify Working Hours weekly list
    await expect(settingsForm.locator('.working-hours')).toBeVisible();

    // Verify Closed Dates card
    await expect(page.locator('.schedule-card', { hasText: 'Ngày nghỉ và ngày đóng cửa' })).toBeVisible();

    // Verify Slots card
    const slotsCard = page.locator('.schedule-card', { hasText: 'Khung giờ theo ngày' });
    await expect(slotsCard).toBeVisible();
    await expect(slotsCard.locator('.slot-filters')).toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 4: Admin Staff Accounts (/admin/users) ---
  test('4. Admin Staff Accounts (/admin/users) - User creation form, Table, Actions, No Header', async () => {
    const usersNav = page.locator('aside button.nav', { hasText: 'Tài khoản nhân viên' });
    await usersNav.click();
    await expect(page).toHaveURL(/\/admin\/users/);
    await expect(usersNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading & Create Form
    await expect(page.locator('h1', { hasText: 'Tài khoản nhân viên' })).toBeVisible();
    const createForm = page.locator('form.create-form');
    await expect(createForm).toBeVisible();
    await expect(createForm.locator('input[name="username"]')).toBeVisible();
    await expect(createForm.locator('input[name="displayName"]')).toBeVisible();
    await expect(createForm.locator('select[name="role"]')).toBeVisible();

    // Verify Users Table
    const table = page.locator('.table-wrap table');
    await expect(table).toBeVisible();
    await expect(table.locator('tbody tr')).not.toHaveCount(0);
    await expect(table).toContainText('@admin');
    await expect(table).toContainText('@staff');

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 5: Parts & Inventory Management (/admin/parts) ---
  test('5. Parts & Inventory (/admin/parts) - Admin creation modal, Table, Search & Filter, No Header', async () => {
    const partsNav = page.locator('aside button.nav', { hasText: 'Phụ tùng & tồn kho' });
    await partsNav.click();
    await expect(page).toHaveURL(/\/admin\/parts/);
    await expect(partsNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading & Add Button in Admin mode
    await expect(page.locator('h1', { hasText: 'Danh mục phụ tùng' })).toBeVisible();
    const addPartBtn = page.locator('button', { hasText: 'Thêm phụ tùng' });
    await expect(addPartBtn).toBeVisible();

    // Verify Toolbar: Search and Filter
    const toolbar = page.locator('.inventory-toolbar');
    await expect(toolbar).toBeVisible();
    const searchInput = toolbar.locator('input[placeholder*="lọc nhớt"]');
    await expect(searchInput).toBeVisible();
    const vehicleTypeSelect = toolbar.locator('label', { hasText: 'Loại xe' }).locator('select');
    await expect(vehicleTypeSelect).toBeVisible();

    // Verify Table card
    const partsTableCard = page.locator('.inventory-table-card');
    await expect(partsTableCard).toBeVisible();

    // Verify Add Part Modal opens and closes properly without header
    await addPartBtn.click();
    const modal = page.locator('.inventory-modal');
    await expect(modal).toBeVisible();
    await expect(modal.locator('h2')).toHaveText('Thêm phụ tùng');
    await assertNoHeader();
    await modal.locator('button[aria-label="Đóng"]').click();
    await expect(modal).not.toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 6: Stock Movements (/staff/stock-movements) ---
  test('6. Stock Movements (/staff/stock-movements) - Receipt form, History table, No Header', async () => {
    const stockNav = page.locator('aside button.nav', { hasText: 'Lịch sử kho' });
    await stockNav.click();
    await expect(page).toHaveURL(/\/staff\/stock-movements/);
    await expect(stockNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading
    await expect(page.locator('h1', { hasText: 'Lịch sử tồn kho' })).toBeVisible();

    // In Admin mode, movement command form and low-stock quick restock panel are visible
    const movementLayout = page.locator('.inventory-command-layout');
    await expect(movementLayout).toBeVisible();
    const partSelect = movementLayout.locator('select');
    await expect(partSelect).toBeVisible();
    const quickRestock = movementLayout.locator('.stock-command-aside');
    await expect(quickRestock).toBeVisible();
    await expect(quickRestock.locator('h3')).toHaveText('Phụ tùng tồn thấp');
    const firstQuickItem = quickRestock.locator('.low-stock-item').first();
    if ((await firstQuickItem.count()) > 0) {
      await firstQuickItem.click();
      await expect(partSelect).not.toHaveValue('');
      await expect(firstQuickItem).toHaveClass(/selected/);
    }

    // Verify History Card & Filters
    const card = page.locator('.inventory-table-card');
    await expect(card).toBeVisible();
    await expect(card.locator('.movement-filters')).toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 7: Intake Schedule & Bookings (/staff/bookings) ---
  test('7. Intake Schedule (/staff/bookings) - Filter, Table, Action buttons, No Header', async () => {
    const bookingsNav = page.locator('aside button.nav', { hasText: 'Lịch tiếp nhận xe' });
    await bookingsNav.click();
    await expect(page).toHaveURL(/\/staff\/bookings/);
    await expect(bookingsNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading
    const heading = page.locator('.intake-heading');
    await expect(heading).toBeVisible();
    await expect(heading.locator('h1')).toHaveText('Lịch tiếp nhận xe');
    const walkInBtn = heading.locator('button', { hasText: 'Tiếp nhận khách tại gara' });
    await expect(walkInBtn).toBeVisible();

    // Verify Filters
    const filters = page.locator('.intake-filters');
    await expect(filters).toBeVisible();
    await expect(filters.locator('input[type="date"]')).toBeVisible();
    await expect(filters.locator('select')).toBeVisible();
    await expect(filters.locator('button', { hasText: 'Làm mới lịch' })).toBeVisible();

    // Verify Bookings list container
    await expect(page.locator('.intake-list')).toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 8: Walk-In Intake Form (/staff/walk-ins) ---
  test('8. Walk-In Intake Form (/staff/walk-ins) - Form inputs, Service choices, No Header', async () => {
    const walkInsNav = page.locator('aside button.nav', { hasText: 'Tiếp nhận tại gara' });
    await walkInsNav.click();
    await expect(page).toHaveURL(/\/staff\/walk-ins/);
    await expect(walkInsNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading
    await expect(page.locator('h1', { hasText: 'Tiếp nhận khách tại gara' })).toBeVisible();

    // Verify Form Fields
    const form = page.locator('form.booking-form');
    await expect(form).toBeVisible();
    await expect(form.locator('input[name="fullName"]')).toBeVisible();
    await expect(form.locator('input[name="phone"]')).toBeVisible();
    await expect(form.locator('select[name="vehicleType"]')).toBeVisible();
    await expect(form.locator('input[name="plateNumber"]')).toBeVisible();
    await expect(form.locator('input[name="brand"]')).toBeVisible();
    await expect(form.locator('input[name="model"]')).toBeVisible();
    await expect(form.locator('textarea[name="note"]')).toBeVisible();
    await expect(form.locator('input[name="odometerKm"]')).toBeVisible();
    await expect(form.locator('textarea[name="conditionNotes"]')).toBeVisible();
    await expect(form.locator('textarea[name="internalNotes"]')).toBeVisible();
    await expect(form.locator('button[type="submit"]')).toContainText('Tiếp nhận và mở phiếu');

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 9: Repair Orders (/staff/repair-orders) ---
  test('9. Repair Orders (/staff/repair-orders) - Table list, Status filters, No Header', async () => {
    const repairsNav = page.locator('aside button.nav', { hasText: 'Phiếu sửa chữa' });
    await repairsNav.click();
    await expect(page).toHaveURL(/\/staff\/repair-orders/);
    await expect(repairsNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading & Toolbar
    await expect(page.locator('h1', { hasText: 'Phiếu sửa chữa' })).toBeVisible();
    await expect(page.locator('.repair-order-toolbar')).toBeVisible();

    // Verify Table card exists
    await expect(page.locator('.inventory-table-card')).toBeVisible();

    // Click first repair order row to open detail
    const firstRow = page.locator('.repair-order-row').first();
    if (await firstRow.isVisible()) {
      await firstRow.click();
      await expect(page).toHaveURL(/\/staff\/repair-orders\/\d+/);
      await assertNoHeader();
      await expect(page.locator('.repair-order-page')).toBeVisible();

      // Return to list
      await page.locator('button.text-button', { hasText: '← Danh sách phiếu' }).click();
      await expect(page).toHaveURL(/\/staff\/repair-orders/);
      await assertNoHeader();
    }

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 10: Invoices (/staff/invoices) ---
  test('10. Invoices (/staff/invoices) - Table list, Status filters, Detail view, No Header', async () => {
    const invoicesNav = page.locator('aside button.nav', { hasText: 'Hóa đơn' });
    await invoicesNav.click();
    await expect(page).toHaveURL(/\/staff\/invoices/);
    await expect(invoicesNav).toHaveAttribute('aria-current', 'page');
    await assertNoHeader();

    // Verify Heading & Filter
    const heading = page.locator('.invoice-heading');
    await expect(heading).toBeVisible();
    await expect(heading.locator('h1')).toHaveText('Hóa đơn');

    const filters = page.locator('.invoice-filters');
    await expect(filters).toBeVisible();
    await expect(filters.locator('select')).toBeVisible();

    // Click first invoice link to open detail
    const firstInvoiceLink = page.locator('button.invoice-link').first();
    if (await firstInvoiceLink.isVisible()) {
      await firstInvoiceLink.click();
      await expect(page).toHaveURL(/\/staff\/invoices\/\d+/);
      await assertNoHeader();
      await expect(page.locator('.invoice-detail-page')).toBeVisible();

      // Return to list
      await page.locator('button.invoice-back', { hasText: '← Danh sách hóa đơn' }).click();
      await expect(page).toHaveURL(/\/staff\/invoices/);
      await assertNoHeader();
    }

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 11: Staff Login & RBAC Boundaries ---
  test('11. Staff Login & RBAC - Bookings default redirect, No Dashboard nav, Access Denied on Admin URLs, No Header', async () => {
    // Log out Admin
    const logoutBtn = page.locator('aside .profile button.outline', { hasText: 'Đăng xuất' });
    await logoutBtn.click();
    await expect(page.locator('.login-shell')).toBeVisible();

    // Log in as Staff
    await page.locator('input[name="username"]').fill('staff');
    await page.locator('input[name="password"]').fill('123456');
    await page.locator('form.login button', { hasText: 'Đăng nhập' }).click();

    // Verify Sidebar for Staff
    const sidebar = page.locator('aside');
    await expect(sidebar.locator('.profile b')).toHaveText('Staff');
    await expect(sidebar.locator('.profile small')).toHaveText('Nhân viên');

    // Admin-only nav buttons (including Dashboard) MUST NOT exist
    await expect(sidebar.locator('button.nav', { hasText: 'Dashboard' })).toHaveCount(0);
    await expect(sidebar.locator('button.nav', { hasText: 'Lịch garage' })).toHaveCount(0);
    await expect(sidebar.locator('button.nav', { hasText: 'Tài khoản nhân viên' })).toHaveCount(0);

    // Verify Staff is automatically routed to /staff/bookings on login
    await expect(page).toHaveURL(/\/staff\/bookings$/);
    await expect(page.locator('h1', { hasText: 'Lịch tiếp nhận xe' })).toBeVisible();
    await assertNoHeader();

    // Direct navigation to /staff while logged in as Staff should redirect to /staff/bookings
    await page.goto('/staff');
    await expect(page).toHaveURL(/\/staff\/bookings$/);
    await expect(page.locator('h1', { hasText: 'Lịch tiếp nhận xe' })).toBeVisible();

    // RBAC 1: Try accessing /admin/reports directly
    await page.goto('/admin/reports');
    await assertNoHeader();
    const deniedReports = page.locator('.inventory-access-denied');
    await expect(deniedReports).toBeVisible();
    await expect(deniedReports.locator('h1')).toHaveText('Trang này dành cho quản trị viên');
    await expect(deniedReports.locator('.muted')).toContainText('không có quyền xem báo cáo');

    // Click "Về lịch tiếp nhận xe"
    await deniedReports.locator('button', { hasText: 'Về lịch tiếp nhận xe' }).click();
    await expect(page).toHaveURL(/\/staff\/bookings$/);

    // RBAC 2: Try accessing /admin/schedule directly
    await page.goto('/admin/schedule');
    await assertNoHeader();
    const deniedSchedule = page.locator('.inventory-access-denied');
    await expect(deniedSchedule).toBeVisible();
    await expect(deniedSchedule.locator('.muted')).toContainText('không có quyền thay đổi cấu hình lịch');

    // RBAC 3: Access /staff/parts as Staff
    await page.goto('/staff/parts');
    await assertNoHeader();
    await expect(page.locator('h1', { hasText: 'Phụ tùng và tồn kho' })).toBeVisible();
    // In Staff mode, Add button must NOT be shown
    await expect(page.locator('button', { hasText: 'Thêm phụ tùng' })).toHaveCount(0);

    // RBAC 4: Try accessing /admin/parts directly as Staff
    await page.goto('/admin/parts');
    await assertNoHeader();
    const deniedParts = page.locator('.inventory-access-denied');
    await expect(deniedParts).toBeVisible();
    await expect(deniedParts.locator('h1')).toHaveText('Trang này dành cho quản trị viên');
    await deniedParts.locator('button', { hasText: 'Mở phụ tùng và tồn kho' }).click();
    await expect(page).toHaveURL(/\/staff\/parts/);

    // RBAC 5: Try accessing /admin/users directly as Staff
    await page.goto('/admin/users');
    await assertNoHeader();
    const deniedUsers = page.locator('.inventory-access-denied');
    await expect(deniedUsers).toBeVisible();
    await expect(deniedUsers.locator('h1')).toHaveText('Trang này dành cho quản trị viên');

    // Bug 1 Verification: When logging in at an admin URL as Staff, auto-redirect to /staff/bookings
    const staffLogoutBtn = page.locator('aside .profile button.outline', { hasText: 'Đăng xuất' });
    await staffLogoutBtn.click();
    await expect(page.locator('.login-shell')).toBeVisible();
    await page.goto('/admin/users');
    await expect(page.locator('.login-shell')).toBeVisible();
    await page.locator('input[name="username"]').fill('staff');
    await page.locator('input[name="password"]').fill('123456');
    await page.locator('form.login button', { hasText: 'Đăng nhập' }).click();
    await expect(page).toHaveURL(/\/staff\/bookings$/);
    await expect(page.locator('h1', { hasText: 'Lịch tiếp nhận xe' })).toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });

  // --- Test 12: Mobile / Responsive Viewport ---
  test('12. Responsive Viewport (800x600) - Layout adaptation, No horizontal scroll, No Header', async () => {
    await page.setViewportSize({ width: 800, height: 600 });
    await page.goto('/staff/parts');
    await assertNoHeader();

    // Verify aside becomes top bar
    const aside = page.locator('aside');
    await expect(aside).toBeVisible();

    // Verify no horizontal overflow on document
    const hasHorizontalOverflow = await page.evaluate(() => {
      return document.documentElement.scrollWidth > document.documentElement.clientWidth;
    });
    expect(hasHorizontalOverflow).toBe(false);

    // Reset viewport size
    await page.setViewportSize({ width: 1280, height: 800 });

    // Finally log out
    const staffLogoutBtn = page.locator('aside .profile button.outline', { hasText: 'Đăng xuất' });
    if (await staffLogoutBtn.isVisible()) {
      await staffLogoutBtn.click();
    }
    await expect(page.locator('.login-shell')).toBeVisible();

    expect(uncaughtExceptions).toEqual([]);
  });
});
