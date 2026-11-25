import { useCallback, useEffect, useMemo, useState } from 'react';
import { ApiError, api } from '../../api/client';
import './schedule.css';

type Hours = { dayOfWeek: number; opensAt: string; closesAt: string };
type Settings = { slotMinutes: number; minimumLeadMinutes: number; maximumAdvanceDays: number; carCapacity: number; motorbikeCapacity: number; generatedThrough: string | null; version: number };
type ScheduleSettings = { settings: Settings; workingHours: Hours[] };
type ClosedDate = { id: string; date: string; reason: string };
type Slot = { id: string; startsAt: string; endsAt: string; vehicleType: 'CAR' | 'MOTORBIKE'; capacity: number; used: number; closed: boolean; manualClosed: boolean; capacityOverride: number | null; version: number };

const weekdays = ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy', 'Chủ Nhật'];
const today = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Asia/Ho_Chi_Minh' });
const shiftDate = (date: string, amount: number) => { const value = new Date(`${date}T12:00:00`); value.setDate(value.getDate() + amount); return value.toLocaleDateString('sv-SE'); };
const localTime = (value: string) => new Intl.DateTimeFormat('vi-VN', { timeZone: 'Asia/Ho_Chi_Minh', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(value));

export function SchedulePage() {
  const [data, setData] = useState<ScheduleSettings | null>(null);
  const [draft, setDraft] = useState<ScheduleSettings | null>(null);
  const [closedDates, setClosedDates] = useState<ClosedDate[]>([]);
  const [slots, setSlots] = useState<Slot[]>([]);
  const [date, setDate] = useState(today());
  const [vehicleType, setVehicleType] = useState<'CAR' | 'MOTORBIKE'>('CAR');
  const [holidayDate, setHolidayDate] = useState(today());
  const [holidayReason, setHolidayReason] = useState('');
  const [capacityDrafts, setCapacityDrafts] = useState<Record<string, string>>({});
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState('');

  const loadSettings = useCallback(async () => {
    const value = await api<ScheduleSettings>('/admin/schedule-settings');
    setData(value); setDraft(structuredClone(value));
    const from = today();
    setClosedDates(await api<ClosedDate[]>(`/admin/closed-dates?from=${from}&through=${shiftDate(from, 90)}`));
  }, []);

  const loadSlots = useCallback(async () => {
    setSlots(await api<Slot[]>(`/admin/slots?date=${date}&vehicleType=${vehicleType}`));
  }, [date, vehicleType]);

  useEffect(() => { setLoading(true); setError(''); void loadSettings().catch(e => setError(errorText(e))).finally(() => setLoading(false)); }, [loadSettings]);
  useEffect(() => { void loadSlots().catch(e => setError(errorText(e))); }, [loadSlots]);

  const notifyFailure = async (cause: unknown) => {
    if (cause instanceof ApiError && cause.status === 409) {
      setError('Dữ liệu lịch vừa được thay đổi ở phiên khác. Đang tải lại dữ liệu mới.');
      setCapacityDrafts({});
      await Promise.all([loadSettings(), loadSlots()]).catch(() => undefined);
    } else setError(errorText(cause));
  };

  async function saveSettings(event: React.FormEvent) {
    event.preventDefault(); if (!draft || busy) return;
    setBusy(true); setMessage(''); setError('');
    try {
      const result = await api<ScheduleSettings>('/admin/schedule-settings', { method: 'PUT', body: JSON.stringify({ slotMinutes: draft.settings.slotMinutes, minimumLeadMinutes: draft.settings.minimumLeadMinutes, maximumAdvanceDays: draft.settings.maximumAdvanceDays, carCapacity: draft.settings.carCapacity, motorbikeCapacity: draft.settings.motorbikeCapacity, expectedVersion: data?.settings.version, workingHours: draft.workingHours }) });
      setData(result); setDraft(structuredClone(result)); setMessage('Đã lưu giờ hoạt động và cấu hình đặt lịch.'); await loadSlots();
    } catch (cause) { await notifyFailure(cause); } finally { setBusy(false); }
  }

  async function regenerate() {
    setBusy(true); setMessage(''); setError('');
    try { const result = await api<{ generatedThrough: string }>('/admin/schedule/regenerate', { method: 'POST', body: '{}' }); setMessage(`Đã sinh lịch đến hết ngày ${result.generatedThrough}.`); await loadSettings(); await loadSlots(); }
    catch (cause) { await notifyFailure(cause); } finally { setBusy(false); }
  }

  async function addHoliday(event: React.FormEvent) {
    event.preventDefault(); if (!data || !holidayReason.trim()) return;
    setBusy(true); setMessage(''); setError('');
    try { await api('/admin/closed-dates', { method: 'POST', body: JSON.stringify({ date: holidayDate, reason: holidayReason.trim(), expectedSettingsVersion: data.settings.version }) }); setHolidayReason(''); setMessage('Đã thêm ngày nghỉ. Lịch đặt đã được đối soát.'); await loadSettings(); await loadSlots(); }
    catch (cause) { await notifyFailure(cause); } finally { setBusy(false); }
  }

  async function removeHoliday(item: ClosedDate) {
    if (!data || !window.confirm(`Xóa ngày nghỉ ${item.date} (${item.reason})?`)) return;
    setBusy(true); setMessage(''); setError('');
    try { await api(`/admin/closed-dates/${item.id}?expectedSettingsVersion=${data.settings.version}`, { method: 'DELETE' }); setMessage('Đã xóa ngày nghỉ và đối soát lại lịch.'); await loadSettings(); await loadSlots(); }
    catch (cause) { await notifyFailure(cause); } finally { setBusy(false); }
  }

  async function updateSlot(slot: Slot, changes: { manualClosed?: boolean; capacityOverride?: number | null }) {
    setBusy(true); setMessage(''); setError('');
    try {
      const result = await api<Slot>(`/admin/slots/${slot.id}`, { method: 'PATCH', body: JSON.stringify({ expectedVersion: slot.version, manualClosed: changes.manualClosed ?? slot.manualClosed, capacityOverride: changes.capacityOverride === undefined ? slot.capacityOverride : changes.capacityOverride }) });
      if (result) setSlots(current => current.map(item => item.id === slot.id ? result : item)); else await loadSlots();
      setCapacityDrafts(current => { const next = { ...current }; delete next[slot.id]; return next; });
      setMessage('Đã cập nhật khung giờ.');
    } catch (cause) { await notifyFailure(cause); } finally { setBusy(false); }
  }

  const groupedHours = useMemo(() => weekdays.map((_, index) => draft?.workingHours.filter(item => item.dayOfWeek === index + 1) ?? []), [draft]);
  const changeSettings = (key: keyof Settings, value: number) => setDraft(current => current ? { ...current, settings: { ...current.settings, [key]: value } } : current);
  const changeHours = (day: number, at: number, key: 'opensAt' | 'closesAt', value: string) => setDraft(current => {
    if (!current) return current;
    let dayIndex = 0;
    return { ...current, workingHours: current.workingHours.map(row => {
      if (row.dayOfWeek !== day) return row;
      const target = dayIndex++ === at;
      return target ? { ...row, [key]: value } : row;
    }) };
  });
  const toggleDay = (day: number, enabled: boolean) => setDraft(current => {
    if (!current) return current;
    const minutes = current.settings.slotMinutes;
    const openMinutes = 8 * 60;
    const closeMinutes = openMinutes + Math.max(minutes, Math.floor((8 * 60) / minutes) * minutes);
    const closesAt = `${String(Math.floor(closeMinutes / 60)).padStart(2, '0')}:${String(closeMinutes % 60).padStart(2, '0')}`;
    return { ...current, workingHours: enabled ? [...current.workingHours, { dayOfWeek: day, opensAt: '08:00', closesAt }] : current.workingHours.filter(row => row.dayOfWeek !== day) };
  });

  if (loading) return <section className="schedule-page"><p>Đang tải cấu hình lịch…</p></section>;
  return <section className="schedule-page">
    <div className="schedule-heading"><div><p className="eyebrow">QUẢN TRỊ VẬN HÀNH</p><h1>Quản lý lịch garage</h1><p className="muted">Thiết lập giờ hoạt động, ngày nghỉ và sức chứa lịch hẹn.</p></div><button disabled={busy} onClick={() => void regenerate()}>Sinh lịch ngay</button></div>
    {error && <p className="schedule-alert error" role="alert">{error}</p>}{message && <p className="schedule-alert notice" role="status">{message}</p>}
    {draft && <form className="schedule-card" onSubmit={saveSettings}>
      <div className="schedule-card-title"><div><h2>Cấu hình đặt lịch</h2><p className="muted">Thay đổi sẽ áp dụng cho lịch chưa bắt đầu.</p></div><button disabled={busy}>Lưu cấu hình</button></div>
      <div className="schedule-settings-grid">
        <label>Thời lượng khung giờ (phút)<input type="number" min="15" max="240" step="15" value={draft.settings.slotMinutes} onChange={e => changeSettings('slotMinutes', Number(e.target.value))} required /></label>
        <label>Thời gian báo trước (phút)<input type="number" min="1" max="10080" value={draft.settings.minimumLeadMinutes} onChange={e => changeSettings('minimumLeadMinutes', Number(e.target.value))} required /></label>
        <label>Số ngày đặt trước<input type="number" min="1" max="90" value={draft.settings.maximumAdvanceDays} onChange={e => changeSettings('maximumAdvanceDays', Number(e.target.value))} required /></label>
        <label>Sức chứa ô tô<input type="number" min="0" max="100" value={draft.settings.carCapacity} onChange={e => changeSettings('carCapacity', Number(e.target.value))} required /></label>
        <label>Sức chứa xe máy<input type="number" min="0" max="100" value={draft.settings.motorbikeCapacity} onChange={e => changeSettings('motorbikeCapacity', Number(e.target.value))} required /></label>
      </div>
      <h3>Giờ hoạt động hàng tuần</h3><div className="working-hours">
        {weekdays.map((name, index) => { const day = index + 1; const periods = groupedHours[index]; return <div className="working-day" key={day}><label className="day-enabled"><input type="checkbox" checked={periods.length > 0} onChange={e => toggleDay(day, e.target.checked)} />{name}</label>{periods.length ? <div className="period-list">{periods.map((period, at) => <div className="period" key={`${day}-${at}`}><input aria-label={`${name} mở cửa`} type="time" value={period.opensAt} onChange={e => changeHours(day, at, 'opensAt', e.target.value)} required /><span>đến</span><input aria-label={`${name} đóng cửa`} type="time" value={period.closesAt} onChange={e => changeHours(day, at, 'closesAt', e.target.value)} required /></div>)}</div> : <span className="closed-day">Nghỉ</span>}</div>; })}
      </div>
    </form>}

    <div className="schedule-card"><div className="schedule-card-title"><div><h2>Ngày nghỉ và ngày đóng cửa</h2><p className="muted">Các ngày trong 90 ngày tới.</p></div></div>
      <form className="holiday-form" onSubmit={addHoliday}><label>Ngày nghỉ<input type="date" value={holidayDate} min={today()} onChange={e => setHolidayDate(e.target.value)} required /></label><label>Lý do<input value={holidayReason} maxLength={200} onChange={e => setHolidayReason(e.target.value)} placeholder="Ví dụ: Nghỉ lễ, bảo trì gara" required /></label><button disabled={busy}>Thêm ngày nghỉ</button></form>
      {closedDates.length ? <div className="schedule-table-wrap"><table><thead><tr><th>Ngày</th><th>Lý do</th><th></th></tr></thead><tbody>{closedDates.map(item => <tr key={item.id}><td>{item.date}</td><td>{item.reason}</td><td><button className="schedule-danger" disabled={busy || item.date < today()} onClick={() => void removeHoliday(item)}>Xóa</button></td></tr>)}</tbody></table></div> : <p className="schedule-empty">Chưa có ngày nghỉ nào trong khoảng thời gian này.</p>}
    </div>

    <div className="schedule-card"><div className="schedule-card-title"><div><h2>Khung giờ theo ngày</h2><p className="muted">Khóa hoặc thay đổi sức chứa cho từng khung giờ.</p></div></div>
      <div className="slot-filters"><label>Ngày<input type="date" value={date} onChange={e => setDate(e.target.value)} /></label><label>Loại xe<select value={vehicleType} onChange={e => setVehicleType(e.target.value as 'CAR' | 'MOTORBIKE')}><option value="CAR">Ô tô</option><option value="MOTORBIKE">Xe máy</option></select></label><div className="slot-legend"><span><i className="legend-open"/>Mở</span><span><i className="legend-manual"/>Admin khóa</span><span><i className="legend-scheduled"/>Ngoài lịch</span></div></div>
      {slots.length ? <div className="schedule-table-wrap"><table><thead><tr><th>Khung giờ</th><th>Trạng thái</th><th>Đã dùng / sức chứa</th><th>Sức chứa riêng</th><th>Khóa thủ công</th></tr></thead><tbody>{slots.map(slot => <tr key={slot.id}><td>{localTime(slot.startsAt)}–{localTime(slot.endsAt)}</td><td><span className={`slot-state ${slot.manualClosed ? 'manual' : slot.closed ? 'scheduled' : slot.used >= (slot.capacityOverride ?? slot.capacity) ? 'full' : 'open'}`}>{slot.manualClosed ? 'Admin khóa' : slot.closed ? 'Ngoài lịch' : slot.used >= (slot.capacityOverride ?? slot.capacity) ? 'Đã đủ chỗ' : 'Đang mở'}</span></td><td>{slot.used} / {slot.capacityOverride ?? slot.capacity}</td><td><form className="capacity-edit" onSubmit={e => { e.preventDefault(); const raw = capacityDrafts[slot.id] ?? (slot.capacityOverride?.toString() ?? ''); void updateSlot(slot, { capacityOverride: raw === '' ? null : Number(raw) }); }}><input aria-label="Sức chứa riêng" type="number" min={slot.used} max="100" value={capacityDrafts[slot.id] ?? (slot.capacityOverride?.toString() ?? '')} placeholder={`${slot.capacity} mặc định`} onChange={e => setCapacityDrafts(current => ({ ...current, [slot.id]: e.target.value }))} /><button className="outline" disabled={busy}>Lưu</button></form></td><td><label className="slot-toggle"><input type="checkbox" checked={slot.manualClosed} disabled={busy || new Date(slot.startsAt) <= new Date()} onChange={e => void updateSlot(slot, { manualClosed: e.target.checked })} />{slot.manualClosed ? 'Đang khóa' : 'Mở'}</label></td></tr>)}</tbody></table></div> : <p className="schedule-empty">Không có khung giờ được sinh cho ngày và loại xe này.</p>}
    </div>
  </section>;
}

function errorText(cause: unknown) {
  if (cause instanceof ApiError) return cause.code === 'STALE_VERSION' ? 'Cấu hình đã thay đổi ở phiên khác. Vui lòng tải lại trang.' : cause.message;
  return cause instanceof Error ? cause.message : 'Không thể tải hoặc lưu cấu hình lịch.';
}
