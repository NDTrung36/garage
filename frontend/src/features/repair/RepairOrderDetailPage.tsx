import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, type GarageUser } from '../../api/client';
import { formatGarageTime } from '../booking/bookingApi';
import { IntakeFields } from '../booking/WalkInForm';
import { readIntakeDraft, type IntakeDraft } from '../booking/intakeApi';
import type { Part } from '../part/types';
import { LaborItemsForm, type RunRepairCommand } from './LaborItemsForm';
import { RepairPartsPanel } from './RepairPartsPanel';
import { listIssueParts } from './partApi';
import { completeRepair, getRepairOrder, patchIntake, repairError, vnd, type RepairOrderDetail } from './repairApi';
import './repair.css';

export function RepairOrderDetailPage({ id, user, onNavigate }: { id: string; user: GarageUser; onNavigate: (path: string) => void }) {
  const [detail, setDetail] = useState<RepairOrderDetail | null>(null);
  const [parts, setParts] = useState<Part[]>([]);
  const [partsError, setPartsError] = useState('');
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);
  const [stockBusy, setStockBusy] = useState(false);
  const [confirmVersion, setConfirmVersion] = useState<number | null>(null);
  const dialog = useRef<HTMLDialogElement>(null);
  const read = useRef<AbortController | null>(null);
  const writing = useRef(false);
  const mounted = useRef(false);

  const refresh = useCallback(async () => {
    if (!mounted.current) throw new DOMException('Phiếu đã đóng', 'AbortError');
    read.current?.abort();
    const controller = new AbortController();
    read.current = controller;
    setLoading(true);
    setLoadError('');
    setPartsError('');
    try {
      const fresh = await getRepairOrder(id, controller.signal);
      controller.signal.throwIfAborted();
      setDetail(fresh);
      if (fresh.status === 'IN_PROGRESS') {
        try {
          const catalog = await listIssueParts(fresh.vehicleType, controller.signal);
          if (!controller.signal.aborted) setParts(catalog.items);
        } catch (cause) {
          if (!controller.signal.aborted) {
            setParts([]);
            setPartsError(repairError(cause));
          }
        }
      }
      controller.signal.throwIfAborted();
      return fresh;
    } catch (cause) {
      if (!controller.signal.aborted) setLoadError(repairError(cause));
      throw cause;
    } finally {
      if (!controller.signal.aborted) setLoading(false);
    }
  }, [id]);
  const reload = useCallback(async () => { await refresh(); }, [refresh]);

  useEffect(() => {
    mounted.current = true;
    void reload().catch(() => {});
    return () => {
      mounted.current = false;
      read.current?.abort();
    };
  }, [reload]);

  const run: RunRepairCommand = async (command) => {
    if (writing.current || stockBusy || loading || loadError || detail?.status !== 'IN_PROGRESS') return false;
    writing.current = true;
    setBusy(true);
    setMessage('');
    try {
      try { await command(); }
      catch (cause) {
        if (!mounted.current) return false;
        const stale = cause instanceof ApiError && (cause.code === 'STALE_VERSION' || cause.code === 'REPAIR_NOT_IN_PROGRESS');
        setMessage(stale ? 'Phiếu đã thay đổi. Hãy đối chiếu thông tin mới trước khi gửi lại.' : repairError(cause));
        if (stale || !(cause instanceof ApiError) || cause.status >= 500) await reload().catch(() => {});
        return false;
      }
      if (mounted.current) await reload().catch(() => {});
      return true;
    } finally {
      writing.current = false;
      if (mounted.current) setBusy(false);
    }
  };

  const back = (
    <button type="button" className="text-button" onClick={() => onNavigate('/staff/repair-orders')}>
      ← Danh sách phiếu
    </button>
  );

  if (!detail) {
    return (
      <div className="repair-order-page">
        <div>{back}</div>
        {loading ? (
          <div className="card inventory-loading" role="status">Đang tải phiếu…</div>
        ) : (
          <div className="inventory-error-panel" role="alert">
            <span>{loadError}</span>
            <button type="button" className="outline" onClick={() => void reload().catch(() => {})}>Tải lại</button>
          </div>
        )}
      </div>
    );
  }

  const completed = detail.status === 'COMPLETED';
  const disabled = loading || busy || stockBusy || Boolean(loadError);
  const totals = detail.totals;
  const vehicleLabel = [detail.vehicleType === 'CAR' ? 'Ô tô' : 'Xe máy', detail.brand, detail.model].filter(Boolean).join(' ');

  return (
    <div className="repair-order-page">
      {/* TIER 1: Unified Compact Command Bar + Inline Totals */}
      <section className="card ro-command-card" aria-label="Thông tin và thao tác phiếu">
        <div className="ro-command-top">
          <div className="ro-command-crumbs">
            {back}
            <span className="ro-crumb-sep" aria-hidden="true">/</span>
            <span className="ro-pill ro-pill-meta">
              {detail.bookingCode} · {detail.bookingSource === 'WALK_IN' ? 'Tại gara' : 'Đặt lịch'}
            </span>
            <span className={`ro-pill ${completed ? 'ro-pill-complete' : 'ro-pill-active'}`}>
              {!completed && <span className="ro-status-dot" aria-hidden="true" />}
              {completed ? 'Đã chốt · chỉ xem' : 'Đang sửa'}
            </span>
            <span className="ro-pill-version" title={`Phiên bản phiếu ${detail.orderVersion}`}>
              v{detail.orderVersion}
            </span>
          </div>

          <div className="ro-command-actions">
            <button
              type="button"
              className="ro-btn-secondary"
              disabled={loading || busy}
              onClick={() => void reload().catch(() => {})}
            >
              {loading ? 'Đang tải…' : 'Làm mới phiếu'}
            </button>
            {!completed && (
              <button
                type="button"
                className="ro-btn-primary"
                disabled={disabled}
                onClick={() => {
                  setConfirmVersion(detail.orderVersion);
                  dialog.current?.showModal();
                }}
              >
                Chốt phiếu và lập hóa đơn
              </button>
            )}
          </div>
        </div>

        <div className="ro-command-bottom">
          <div className="ro-identity">
            <h1 className="ro-tabular">Phiếu #{detail.repairOrderId}</h1>
            <div className="ro-chip">
              <b>{detail.contactName}</b>
              <span className="ro-chip-muted ro-tabular">· {detail.contactPhone}</span>
            </div>
            <div className="ro-chip">
              <span className="ro-plate">{detail.plate}</span>
              <span className="ro-chip-muted">{vehicleLabel}</span>
            </div>
          </div>

          <div className="ro-totals-strip" aria-label="Tổng chi phí phiếu">
            <div className="ro-total-item">
              <span>Công việc</span>
              <b>{vnd(totals.laborAmount)}</b>
            </div>
            <span className="ro-total-sep" aria-hidden="true" />
            <div className="ro-total-item">
              <span>Phụ tùng</span>
              <b>{vnd(totals.partAmount)}</b>
            </div>
            <div className="ro-total-grand">
              <span>Tổng phiếu</span>
              <b>{vnd(totals.totalAmount)}</b>
            </div>
          </div>
        </div>
      </section>

      {loadError && (
        <p className="inventory-error-panel" role="alert">
          {loadError} Hãy làm mới phiếu trước khi tiếp tục.
        </p>
      )}
      {message && <p className="intake-feedback" role="alert">{message}</p>}

      {detail.invoice && (
        <section className="card ro-invoice-strip" aria-label="Hóa đơn">
          <div className="ro-invoice-main">
            <h2>Hóa đơn {detail.invoice.code}</h2>
            <span className={`ro-pill ${detail.invoice.paymentStatus === 'PAID' ? 'ro-pill-active' : 'ro-pill-meta'}`}>
              {detail.invoice.paymentStatus === 'PAID' ? 'Đã thanh toán' : 'Chưa thanh toán'}
            </span>
            <p className="ro-invoice-meta ro-tabular">
              <b>{vnd(detail.invoice.totalAmount)}</b> · Lập lúc {formatGarageTime(detail.invoice.issuedAt)}
            </p>
          </div>
          <button
            type="button"
            className="ro-btn-secondary"
            onClick={() => onNavigate(`/staff/invoices/${detail.invoice!.id}`)}
          >
            Xem hóa đơn →
          </button>
        </section>
      )}

      {/* TIER 2: Compact 2-Column Info Strip */}
      <div className="ro-info-grid">
        <IntakeInfo detail={detail} disabled={disabled} run={run} />
        <section className="card ro-panel" aria-label="Dịch vụ khách yêu cầu">
          <div className="ro-panel-head">
            <div className="ro-panel-title">
              <h2>Dịch vụ khách yêu cầu</h2>
            </div>
            <span className="ro-panel-badge neutral">{detail.requestedServices.length} dịch vụ</span>
          </div>
          {detail.requestedServices.length ? (
            <ul className="ro-services-list">
              {detail.requestedServices.map((service) => (
                <li key={service.id}>
                  <span className="ro-service-name">{service.name}</span>
                  <span className="ro-service-price">Tham khảo {vnd(service.referencePrice)}</span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="ro-empty-inline">Không có dịch vụ đặt trước.</p>
          )}
        </section>
      </div>

      {/* TIER 3: Main 2-Column Split Workspace (Labor | Parts) */}
      <div className="ro-workspace-grid">
        <LaborItemsForm detail={detail} disabled={disabled} run={run} />
        <RepairPartsPanel
          detail={detail}
          issueParts={parts}
          partsError={partsError}
          partsLoading={loading}
          userId={user.id}
          onRefresh={refresh}
          onChanged={reload}
          onRefreshParts={reload}
          disabled={busy || Boolean(loadError)}
          onBusyChange={setStockBusy}
        />
      </div>

      {!completed && (
        <dialog
          ref={dialog}
          className="card repair-complete-dialog"
          aria-labelledby="complete-title"
          {...({ closedby: 'closerequest' } as Record<string, string>)}
        >
          <h2 id="complete-title">Chốt phiếu #{id}?</h2>
          <p>
            Hóa đơn sẽ được lập với tổng tiền <b className="ro-tabular">{vnd(totals.totalAmount)}</b>. Sau khi chốt, phiếu chỉ có thể xem.
          </p>
          <div className="ro-dialog-actions">
            <form method="dialog">
              <button type="submit" className="ro-btn-secondary" autoFocus>Quay lại</button>
            </form>
            <button
              type="button"
              className="ro-btn-primary"
              disabled={disabled || confirmVersion !== detail.orderVersion}
              onClick={() => {
                if (confirmVersion !== detail.orderVersion) return;
                dialog.current?.close();
                void run(async () => {
                  const result = await completeRepair(id, detail.orderVersion);
                  if (!result?.invoice?.code) throw new Error('Thiếu hóa đơn');
                  if (!mounted.current) return;
                  read.current?.abort();
                  setDetail({
                    ...detail,
                    status: 'COMPLETED',
                    bookingStatus: 'COMPLETED',
                    invoice: result.invoice,
                    orderVersion: result.version,
                    completedAt: result.completedAt,
                    totals: { ...detail.totals, totalAmount: result.invoice.totalAmount },
                  });
                });
              }}
            >
              Xác nhận chốt phiếu
            </button>
          </div>
        </dialog>
      )}
    </div>
  );
}

function IntakeInfo({ detail, disabled, run }: { detail: RepairOrderDetail; disabled: boolean; run: RunRepairCommand }) {
  const [draft, setDraft] = useState<IntakeDraft | null>(null);
  const [version, setVersion] = useState(detail.orderVersion);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const readOnly = detail.status === 'COMPLETED';
  const stale = version !== detail.orderVersion;

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!draft || stale || readOnly || disabled) return;
    const { details, errors: validation } = readIntakeDraft(draft);
    setErrors(validation);
    if (Object.keys(validation).length) return;
    if (
      await run(() =>
        patchIntake(
          detail.repairOrderId,
          {
            odometerKm: details.odometerKm,
            conditionNotes: details.conditionNotes.trim() || null,
            internalNotes: details.internalNotes.trim() || null,
          },
          version,
        ),
      )
    ) {
      setDraft(null);
    }
  }

  return (
    <section className="card ro-panel" aria-label="Hồ sơ tiếp nhận">
      <div className="ro-panel-head">
        <div className="ro-panel-title">
          <h2>Hồ sơ tiếp nhận</h2>
          <span className="ro-panel-badge neutral">NV #{detail.receivedBy}</span>
        </div>
        {!readOnly && !draft && (
          <button
            type="button"
            className="ro-btn-ghost"
            disabled={disabled}
            onClick={() => {
              setVersion(detail.orderVersion);
              setErrors({});
              setDraft({
                odometerKm: detail.odometerKm?.toString() ?? '',
                conditionNotes: detail.conditionNotes ?? '',
                internalNotes: detail.internalNotes ?? '',
              });
            }}
          >
            Sửa thông tin nhận xe
          </button>
        )}
      </div>

      <dl className="ro-facts-grid">
        <div>
          <dt>Thời điểm nhận</dt>
          <dd className="ro-tabular">{formatGarageTime(detail.receivedAt)}</dd>
        </div>
        <div>
          <dt>Số km hiện tại</dt>
          <dd className="ro-tabular">{detail.odometerKm == null ? '—' : `${detail.odometerKm.toLocaleString('vi-VN')} km`}</dd>
        </div>
        <div>
          <dt>Tình trạng xe</dt>
          <dd>{detail.conditionNotes || '—'}</dd>
        </div>
        <div>
          <dt>Ghi chú nội bộ</dt>
          <dd>{detail.internalNotes || '—'}</dd>
        </div>
        {detail.completedAt && (
          <div>
            <dt>Hoàn tất</dt>
            <dd className="ro-tabular">
              {formatGarageTime(detail.completedAt)}
              {detail.completedBy && ` · NV #${detail.completedBy}`}
            </dd>
          </div>
        )}
      </dl>

      {!readOnly && draft && (
        <form className="ro-intake-edit" onSubmit={(event) => void submit(event)}>
          <fieldset disabled={disabled}>
            <legend>Sửa thông tin nhận xe</legend>
            {stale && (
              <p className="intake-feedback">
                Hãy đối chiếu với hồ sơ mới ở trên.{' '}
                <button type="button" className="ro-btn-secondary" onClick={() => setVersion(detail.orderVersion)}>
                  Đã đối chiếu hồ sơ
                </button>
              </p>
            )}
            <IntakeFields draft={draft} onChange={setDraft} errors={errors} />
            <div className="repair-inline-actions">
              <button type="button" className="ro-btn-secondary" onClick={() => setDraft(null)}>Hủy sửa</button>
              <button type="submit" className="ro-btn-primary" disabled={stale}>Lưu thông tin nhận xe</button>
            </div>
          </fieldset>
        </form>
      )}
    </section>
  );
}
