import { useEffect, useState } from 'react';
import { api, ApiError } from '../../api/client';
import './reports.css';

type Report = {
  from: string; through: string; lowStockThreshold: number;
  bookings: { date: string; status: string; source: string; vehicleType: string; count: number }[];
  revenue: { paidTotal: number; paidCount: number; unpaidTotal: number; unpaidCount: number };
  popularServices: { serviceName: string; bookingCount: number }[];
  lowStockParts: { code: string; name: string; unit: string; vehicleType: string; stockQuantity: number }[];
};

const formatMoney = (amount: number) => `${amount.toLocaleString('vi-VN')} ₫`;
const dateString = (date: Date) => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }).format(date);
const statusNames: Record<string, string> = { CONFIRMED: 'Đã xác nhận', CHECKED_IN: 'Đã tiếp nhận', COMPLETED: 'Hoàn tất', CANCELLED: 'Đã hủy', NO_SHOW: 'Không đến' };
const vehicleTypeNames: Record<string, string> = { CAR: 'Ô tô', MOTORBIKE: 'Xe máy', BOTH: 'Cả hai' };
const vehicleTypeName = (type: string) => vehicleTypeNames[type] ?? type;

export function AdminReportsPage() {
  const today = dateString(new Date());
  const [from, setFrom] = useState(() => dateString(new Date(Date.now() - 29 * 86_400_000)));
  const [through, setThrough] = useState(today);
  const [threshold, setThreshold] = useState('5');
  const [report, setReport] = useState<Report | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function load(event?: React.FormEvent) {
    event?.preventDefault(); setBusy(true); setError('');
    try {
      const query = new URLSearchParams({ from, through, lowStockThreshold: threshold });
      setReport(await api<Report>(`/admin/reports?${query}`));
    } catch (cause) {
      setError(cause instanceof ApiError && cause.status === 400 ? 'Chọn khoảng ngày tối đa 366 ngày và ngưỡng tồn từ 0 đến 1.000.000.' : cause instanceof Error ? cause.message : 'Không tải được báo cáo.');
    } finally { setBusy(false); }
  }

  useEffect(() => { void load(); }, []);

  function exportCsv() {
    if (!report) return;
    const rows: string[][] = [
      ['BÁO CÁO VẬN HÀNH GARAGE', `${report.from} – ${report.through}`],
      [],
      ['TỔNG QUÁT'],
      ['Chỉ số', 'Giá trị', 'Đơn vị'],
      ['Lượt đặt và tiếp nhận', String(bookingTotal), 'lượt'],
      ['Doanh thu đã thu', String(report.revenue.paidTotal), 'VND'],
      ['Số hóa đơn đã thu', String(report.revenue.paidCount), 'hóa đơn'],
      ['Còn phải thu', String(report.revenue.unpaidTotal), 'VND'],
      ['Số hóa đơn chưa thu', String(report.revenue.unpaidCount), 'hóa đơn'],
      ['Phụ tùng tồn thấp', String(report.lowStockParts.length), 'mã phụ tùng'],
      ['Ngưỡng tồn thấp', String(report.lowStockThreshold), 'đơn vị tồn kho'],
      [],
      ['CHI TIẾT'],
      ['Nhóm dữ liệu', 'Ngày', 'Trạng thái', 'Nguồn', 'Loại xe', 'Mã phụ tùng', 'Tên dịch vụ hoặc phụ tùng', 'Số lượt', 'Tồn kho', 'Đơn vị tồn kho'],
      ...report.bookings.map(row => [
        'Lịch hẹn', row.date, statusNames[row.status] ?? row.status,
        row.source === 'WALK_IN' ? 'Khách vãng lai' : 'Đặt online',
        vehicleTypeName(row.vehicleType), '', '', String(row.count), '', '',
      ]),
      ...report.popularServices.map(row => [
        'Dịch vụ phổ biến', '', '', '', '', '', row.serviceName, String(row.bookingCount), '', '',
      ]),
      ...report.lowStockParts.map(row => [
        'Phụ tùng tồn thấp', '', '', '', vehicleTypeName(row.vehicleType),
        row.code, row.name, '', String(row.stockQuantity), row.unit,
      ]),
    ];
    const csv = `\uFEFF${rows.map(row => row.map(value => {
      const safeValue = /^[=+@\-]/.test(value) ? `'${value}` : value;
      return `"${safeValue.replaceAll('"', '""')}"`;
    }).join(',')).join('\r\n')}`;
    const link = document.createElement('a'); link.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    link.download = `garage-report-${report.from}-${report.through}.csv`; link.click(); URL.revokeObjectURL(link.href);
  }

  const dailyTotal = new Map<string, number>();
  for (const booking of report?.bookings ?? []) dailyTotal.set(booking.date, (dailyTotal.get(booking.date) ?? 0) + booking.count);
  const maxDaily = Math.max(1, ...dailyTotal.values());
  const bookingTotal = (report?.bookings ?? []).reduce((sum, row) => sum + row.count, 0);
  const serviceTotal = (report?.popularServices ?? []).reduce((sum, row) => sum + row.bookingCount, 0);
  const periodDays = [...dailyTotal].sort(([first], [second]) => first.localeCompare(second));

  function setPreset(days: number) {
    const end = dateString(new Date());
    setThrough(end);
    setFrom(dateString(new Date(Date.now() - days * 86_400_000)));
  }

  return <section className="admin-reports">
    <div className="report-heading"><div><p className="eyebrow">QUẢN TRỊ</p><h1>Báo cáo vận hành</h1><p className="muted">Theo dõi lịch hẹn, thanh toán và tồn kho theo kỳ.</p></div><button onClick={exportCsv} disabled={!report}>↓ &nbsp;Xuất CSV</button></div>
    <form className="report-filters card" onSubmit={event => void load(event)}>
      <label>Từ ngày<input type="date" value={from} max={through} onChange={event => setFrom(event.target.value)} required /></label>
      <label>Đến ngày<input type="date" value={through} min={from} onChange={event => setThrough(event.target.value)} required /></label>
      <div className="report-presets"><button type="button" className="outline" onClick={() => setPreset(0)}>Hôm nay</button><button type="button" className="outline" onClick={() => setPreset(6)}>7 ngày qua</button><button type="button" className="outline" onClick={() => { const now = new Date(); setFrom(dateString(new Date(now.getFullYear(), now.getMonth(), 1))); setThrough(dateString(now)); }}>Tháng này</button></div>
      <label>Ngưỡng tồn thấp<input type="number" min="0" max="1000000" step="0.001" value={threshold} onChange={event => setThreshold(event.target.value)} required /></label>
      <button disabled={busy}>{busy ? 'Đang tải…' : 'Xem báo cáo'}</button>
    </form>
    {error && <p className="error" role="alert">{error}</p>}{busy && !report && <p className="muted">Đang tải số liệu…</p>}
    {report && <>
      <div className="report-kpis">
        <article className="card report-kpi"><span>Lượt đặt và tiếp nhận</span><b>{bookingTotal.toLocaleString('vi-VN')}</b><small>{report.bookings.filter(row => row.source === 'ONLINE').reduce((sum, row) => sum + row.count, 0)} đặt online · {report.bookings.filter(row => row.source === 'WALK_IN').reduce((sum, row) => sum + row.count, 0)} vãng lai</small></article>
        <article className="card report-kpi paid"><span>Đã thu trong kỳ</span><b>{formatMoney(report.revenue.paidTotal)}</b><small>{report.revenue.paidCount} hóa đơn</small></article>
        <article className="card report-kpi unpaid"><span>Chưa thanh toán*</span><b>{formatMoney(report.revenue.unpaidTotal)}</b><small>{report.revenue.unpaidCount} hóa đơn phát hành trong kỳ</small></article>
        <article className="card report-kpi low"><span>Phụ tùng tồn thấp</span><b>{report.lowStockParts.length}</b><small>Ngưỡng ≤ {report.lowStockThreshold} đơn vị</small></article>
      </div>
      <div className="report-grid">
        <article className="card report-panel"><h2>Lịch hẹn theo ngày</h2><p className="muted">Theo ngày tạo, gồm cả lịch online và khách vãng lai.</p>
          {periodDays.length ? <div className="report-chart" role="img" aria-label="Biểu đồ lượt đặt và tiếp nhận theo ngày">{periodDays.map(([day, count]) => <div className="report-column" key={day} title={`${day}: ${count} lượt`}><b>{count}</b><i style={{ height: `${Math.max(4, count / maxDaily * 100)}%` }} /><time>{day.slice(8)}</time></div>)}</div> : <p className="report-empty">Không có lịch hẹn trong kỳ.</p>}
          <div className="report-table-wrap"><table><thead><tr><th>Ngày</th><th>Trạng thái</th><th>Nguồn</th><th>Loại xe</th><th>Lượt</th></tr></thead><tbody>{report.bookings.map((row, index) => <tr key={`${row.date}-${row.status}-${row.source}-${row.vehicleType}-${index}`}><td>{row.date}</td><td>{statusNames[row.status] ?? row.status}</td><td>{row.source === 'WALK_IN' ? 'Vãng lai' : 'Online'}</td><td>{row.vehicleType === 'CAR' ? 'Ô tô' : 'Xe máy'}</td><td>{row.count}</td></tr>)}</tbody></table></div>
        </article>
        <article className="card report-panel"><h2>Dịch vụ phổ biến</h2><p className="muted">Các dịch vụ được khách yêu cầu nhiều nhất trong kỳ.</p>{report.popularServices.length ? <ol className="popular-services">{report.popularServices.map((row, index) => <li key={row.serviceName}><div className="popular-name"><span>{index + 1}. {row.serviceName}</span><b>{row.bookingCount}</b></div><div className="popular-track"><i style={{ width: `${Math.max(4, row.bookingCount / serviceTotal * 100)}%` }} /></div></li>)}</ol> : <p className="report-empty">Chưa có dịch vụ được đặt trong kỳ.</p>}</article>
        <article className="card report-panel report-wide"><h2>Phụ tùng cần lưu ý</h2><p className="muted">Danh sách tồn kho hiện tại không vượt ngưỡng đã chọn.</p>{report.lowStockParts.length ? <div className="report-table-wrap"><table><thead><tr><th>Mã</th><th>Phụ tùng</th><th>Loại xe</th><th>Tồn</th></tr></thead><tbody>{report.lowStockParts.map(row => <tr key={row.code}><td>{row.code}</td><td>{row.name}</td><td>{row.vehicleType === 'BOTH' ? 'Cả hai' : row.vehicleType === 'CAR' ? 'Ô tô' : 'Xe máy'}</td><td>{row.stockQuantity} {row.unit}</td></tr>)}</tbody></table></div> : <p className="report-empty">Không có phụ tùng dưới ngưỡng.</p>}</article>
      </div>
      <p className="report-footnote">* Chưa thanh toán tính trên hóa đơn phát hành trong kỳ. Doanh thu tính theo thời điểm ghi nhận thanh toán trong kỳ.</p>
    </>}
  </section>;
}
