import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError } from '../../api/client';
import { formatGarageTime, garageDate, type VehicleType } from './bookingApi';
import {
  cancelBooking, listRescheduleSlots, markBookingNoShow, rescheduleBooking,
  type AvailableSlot, type BookingManagementResult, type StaffBooking,
} from './intakeApi';

export type BookingAction = 'reschedule' | 'cancel' | 'no-show';
type Props = {
  userId: string;
  booking: BookingReference;
  action: BookingAction;
  onClose: () => void;
  onChanged: (result: BookingManagementResult) => void;
  onRefresh: (message?: string) => void;
  onPendingChange: () => void;
};
type BookingReference = Pick<StaffBooking, 'id' | 'code' | 'startsAt' | 'endsAt' | 'vehicleType' | 'slotId' | 'version'>;
type Pending = {
  booking: BookingReference; action: BookingAction; key: string; date: string; slotId: string;
  targetStartsAt?: string; reason: string; expectedVersion: number;
};

function pendingPrefix(userId: string) {
  return `garage.booking-management.v2:${userId}:`;
}

function pendingKey(userId: string, bookingId: string, action: BookingAction) {
  return pendingPrefix(userId) + bookingId + ':' + action;
}

export function listPendingManagement(userId: string): Pending[] {
  const pending: Pending[] = [];
  try {
    for (const key of Object.keys(sessionStorage)) {
      if (!key.startsWith(pendingPrefix(userId))) continue;
      try {
        const entry = JSON.parse(sessionStorage.getItem(key) ?? 'null') as Pending | null;
        if (entry && ['reschedule', 'cancel', 'no-show'].includes(entry.action)
            && typeof entry.booking?.id === 'string' && typeof entry.booking.code === 'string'
            && key === pendingKey(userId, entry.booking.id, entry.action)
            && typeof entry.key === 'string' && typeof entry.date === 'string'
            && typeof entry.slotId === 'string' && typeof entry.reason === 'string'
            && Number.isSafeInteger(entry.expectedVersion) && entry.expectedVersion >= 0) pending.push(entry);
      } catch { /* Ignore malformed entries. */ }
    }
  } catch { /* Storage may be unavailable. */ }
  return pending;
}

function dateOf(value: string) {
  return garageDate(new Date(value));
}

export function BookingManagementForm({ userId, booking, action, onClose, onChanged, onRefresh, onPendingChange }: Props) {
  const [date, setDate] = useState(booking.startsAt ? dateOf(booking.startsAt) : garageDate());
  const [slots, setSlots] = useState<AvailableSlot[]>([]);
  const [slotId, setSlotId] = useState('');
  const [reason, setReason] = useState('');
  const [message, setMessage] = useState('');
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [loadedDate, setLoadedDate] = useState('');
  const [slotReload, setSlotReload] = useState(0);
  const [busy, setBusy] = useState(false);
  const [retryAt, setRetryAt] = useState(0);
  const [nowMs, setNowMs] = useState(() => Date.now());
  const [retryPending, setRetryPending] = useState<Pending | null>(() => listPendingManagement(userId)
    .find(entry => entry.booking.id === booking.id && entry.action === action) ?? null);
  const request = useRef<AbortController | null>(null);
  const form = useRef<HTMLFormElement>(null);

  useEffect(() => {
    form.current?.focus();
    return () => request.current?.abort();
  }, []);

  useEffect(() => {
    if (retryAt <= Date.now()) return;
    setNowMs(Date.now());
    const timer = window.setInterval(() => {
      const current = Date.now();
      setNowMs(current);
      if (current >= retryAt) window.clearInterval(timer);
    }, 250);
    return () => window.clearInterval(timer);
  }, [retryAt]);

  useEffect(() => {
    if (action !== 'reschedule') return;
    const controller = new AbortController();
    setLoadingSlots(true);
    if (slotReload === 0) setMessage('');
    void listRescheduleSlots(date, booking.vehicleType as VehicleType, controller.signal).then((available) => {
      if (controller.signal.aborted) return;
      const choices = available.filter((slot) => slot.id !== booking.slotId);
      setSlots(choices);
      setSlotId(choices[0]?.id ?? '');
      setLoadedDate(date);
    }).catch((cause) => {
      if (!controller.signal.aborted) setMessage(cause instanceof Error ? cause.message : 'Không tải được khung giờ.');
    }).finally(() => { if (!controller.signal.aborted) setLoadingSlots(false); });
    return () => controller.abort();
  }, [action, booking.slotId, booking.vehicleType, date, slotReload]);

  const ended = booking.endsAt !== null && Date.now() > Date.parse(booking.endsAt);
  const title = action === 'reschedule' ? 'Đổi lịch hẹn' : action === 'cancel' ? 'Hủy lịch hẹn' : 'Xác nhận khách không đến';

  function pendingRequest(): Pending {
    if (retryPending) return retryPending;
    const { id, code, startsAt, endsAt, vehicleType, slotId: originalSlotId, version } = booking;
    const value = { booking: { id, code, startsAt, endsAt, vehicleType, slotId: originalSlotId, version }, action,
      key: crypto.randomUUID(), date, slotId, targetStartsAt: slots.find(slot => slot.id === slotId)?.startsAt,
      reason: reason.trim(), expectedVersion: version };
    try { sessionStorage.setItem(pendingKey(userId, id, action), JSON.stringify(value)); } catch { /* Keep in-memory retry. */ }
    setRetryPending(value);
    onPendingChange();
    return value;
  }

  function clearPending() {
    try { sessionStorage.removeItem(pendingKey(userId, booking.id, action)); } catch { /* Ignore unavailable storage. */ }
    setRetryPending(null);
    onPendingChange();
  }

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || retryPending) return;
    if (action === 'cancel' && !reason.trim()) { setMessage('Nhập lý do hủy lịch.'); return; }
    if (action === 'reschedule' && (loadedDate !== date || !slotId)) { setMessage('Chọn khung giờ mới còn chỗ.'); return; }
    if (action === 'no-show' && !ended) return;
    const pending = pendingRequest();
    await send(pending);
  }

  async function send(pending: Pending) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setBusy(true);
    setMessage('');
    try {
      const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(15_000)]);
      let result: BookingManagementResult;
      if (action === 'reschedule') result = await rescheduleBooking(booking.id, pending.expectedVersion, pending.slotId,
        pending.reason, pending.key, signal);
      else if (action === 'cancel') result = await cancelBooking(booking.id, pending.expectedVersion,
        pending.reason, pending.key, signal);
      else result = await markBookingNoShow(booking.id, pending.expectedVersion, pending.key, signal);
      const status = action === 'reschedule' ? 'CONFIRMED' : action === 'cancel' ? 'CANCELLED' : 'NO_SHOW';
      if (result?.bookingId !== booking.id || result.bookingCode !== booking.code || result.bookingStatus !== status
          || result.bookingVersion !== pending.expectedVersion + 1
          || result.slotId !== (action === 'reschedule' ? pending.slotId : pending.booking.slotId)
          || typeof result.startsAt !== 'string' || !Number.isFinite(Date.parse(result.startsAt))
          || typeof result.endsAt !== 'string' || !Number.isFinite(Date.parse(result.endsAt))) {
        throw new Error('Phản hồi quản lý lịch không hợp lệ.');
      }
      if (!controller.signal.aborted) {
        clearPending();
        onChanged(result);
      }
    } catch (cause) {
      if (controller.signal.aborted) return;
      if (cause instanceof ApiError && cause.status === 409) {
        clearPending();
        setMessage(cause.message);
        if (cause.code === 'STALE_VERSION' || cause.code === 'BOOKING_STATE_CONFLICT') {
          onRefresh(cause.message);
        } else if (action === 'reschedule' && (cause.code === 'SLOT_FULL' || cause.code === 'SLOT_UNAVAILABLE')) {
          setSlotReload((value) => value + 1);
        }
      } else if (cause instanceof ApiError && cause.status < 500 && cause.code !== 'CSRF_INVALID' && cause.code !== 'CSRF_UNAVAILABLE') {
        clearPending();
        setMessage(cause.message);
      } else {
        setRetryPending(pending);
        const waitMs = cause instanceof ApiError ? cause.retryAfterMs ?? 0 : 0;
        if (waitMs > 0) setRetryAt(Date.now() + waitMs);
        setMessage(cause instanceof ApiError && cause.status === 503
          ? cause.message
          : 'Chưa rõ máy chủ đã lưu thao tác hay chưa. Gửi lại đúng yêu cầu để đối soát.');
      }
    } finally {
      request.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  return <form ref={form} tabIndex={-1} className="card intake-card booking-form booking-management" onSubmit={submit} aria-busy={busy}>
    <h2>{title} · {booking.code}</h2>
    <p className="muted">{booking.startsAt ? formatGarageTime(booking.startsAt) : '—'}</p>
    {retryPending && <p>{action === 'reschedule' && <>Khung giờ đã gửi: {retryPending.targetStartsAt
      ? formatGarageTime(retryPending.targetStartsAt) : `${retryPending.date} · slot ${retryPending.slotId}`}. </>}
      {retryPending.reason && <>Lý do đã gửi: {retryPending.reason}</>}</p>}
    {action === 'reschedule' && !retryPending && <>
      <label>Ngày hẹn mới<input type="date" value={date} disabled={busy || !!retryPending}
        min={garageDate()} onChange={(event) => {
          if (!event.target.value || event.target.value === date) return;
          setLoadedDate(''); setSlotId(''); setSlots([]); setDate(event.target.value);
        }} /></label>
      <label>Khung giờ mới<select value={slotId} disabled={busy || loadingSlots || !slots.length || !!retryPending}
        onChange={(event) => setSlotId(event.target.value)}>
        {slots.length ? slots.map((slot) => <option key={slot.id} value={slot.id}>
          {formatGarageTime(slot.startsAt)} · còn {slot.remainingCapacity} chỗ
        </option>) : <option value="">{loadingSlots ? 'Đang tải khung giờ…' : 'Không có khung giờ phù hợp'}</option>}
      </select></label>
      <label>Ghi chú (không bắt buộc)<input value={reason} maxLength={500} disabled={busy || !!retryPending}
        onChange={(event) => setReason(event.target.value)} /></label>
    </>}
    {action === 'cancel' && !retryPending && <label>Lý do hủy<input required value={reason} maxLength={500} disabled={busy}
      onChange={(event) => setReason(event.target.value)} /></label>}
    {action === 'no-show' && <p>Chỉ đánh dấu khi đã qua giờ kết thúc {booking.endsAt ? formatGarageTime(booking.endsAt) : 'khung giờ'}.</p>}
    {message && <p className="intake-feedback" role="alert">{message}</p>}
    <div className="intake-actions">
      <button type="button" className="outline" disabled={busy} onClick={retryPending ? () => onRefresh() : onClose}>
        {retryPending ? 'Đối chiếu lịch' : 'Đóng'}
      </button>
      {retryPending
        ? (() => {
            const waitSeconds = retryAt > nowMs ? Math.ceil((retryAt - nowMs) / 1000) : 0;
            return <button type="button" disabled={busy || waitSeconds > 0} onClick={() => void send(retryPending)}>
              {waitSeconds > 0 ? `Thử lại sau ${waitSeconds}s` : 'Gửi lại cùng mã yêu cầu'}
            </button>;
          })()
        : <button type="submit" disabled={busy || (action === 'no-show' && !ended) || (action === 'reschedule' && (loadedDate !== date || !slotId))}>
          {busy ? 'Đang xử lý…' : action === 'reschedule' ? 'Xác nhận đổi lịch' : action === 'cancel' ? 'Xác nhận hủy lịch' : 'Đánh dấu không đến'}
        </button>}
    </div>
  </form>;
}
