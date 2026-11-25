import { useState, type FormEvent } from 'react';
import { formatQuantity } from '../inventory/types';
import { positiveQuantity, removeLabor, saveLabor, vnd, type LaborItem, type RepairOrderDetail } from './repairApi';

export type RunRepairCommand = (command: () => Promise<unknown>) => Promise<boolean>;
type Draft = { description: string; quantity: string; price: string; serviceId: string };
const emptyDraft: Draft = { description: '', quantity: '1', price: '', serviceId: '' };

export function LaborItemsForm({ detail, disabled, run }: {
  detail: RepairOrderDetail; disabled: boolean; run: RunRepairCommand;
}) {
  const readOnly = detail.status === 'COMPLETED';
  const [draft, setDraft] = useState(emptyDraft);
  const [editing, setEditing] = useState<{ id: string; version: number } | null>(null);
  const [errors, setErrors] = useState<Partial<Record<keyof Draft, string>>>({});
  const current = detail.laborItems.find((item) => item.id === editing?.id);
  const stale = editing !== null && editing.version !== detail.orderVersion;

  function edit(item: LaborItem) {
    setEditing({ id: item.id, version: detail.orderVersion });
    setDraft({ description: item.description, quantity: formatQuantity(item.quantity), price: String(item.unitPrice), serviceId: '' });
    setErrors({});
  }
  function reset() {
    setEditing(null);
    setDraft(emptyDraft);
    setErrors({});
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (disabled || readOnly || stale || (editing && !current)) return;
    const description = draft.description.trim();
    const quantity = draft.quantity.trim();
    const price = draft.price.trim();
    const unitPrice = Number(price);
    const next: typeof errors = {};
    if (!description || description.length > 200) next.description = 'Nhập mô tả từ 1 đến 200 ký tự.';
    if (!positiveQuantity(quantity)) next.quantity = 'Nhập số công dương, tối đa 15 chữ số nguyên và 3 chữ số thập phân.';
    if (!/^\d+$/.test(price) || !Number.isSafeInteger(unitPrice) || unitPrice < 0) {
      next.price = 'Nhập số nguyên từ 0 đến 9.007.199.254.740.991 đồng.';
    }
    setErrors(next);
    if (Object.keys(next).length) return;
    if (
      await run(() =>
        saveLabor(
          detail.repairOrderId,
          { description, quantity, unitPrice },
          editing?.version ?? detail.orderVersion,
          editing?.id,
          draft.serviceId,
        ),
      )
    ) {
      reset();
    }
  }

  const showServicePicker = !editing && detail.requestedServices.length > 0;

  return (
    <section className="card ro-work-card" aria-label="Công việc thực tế">
      <div className="ro-work-head">
        <div>
          <h2>Công việc thực tế</h2>
          <p className="ro-work-sub">{detail.laborItems.length} hạng mục công việc</p>
        </div>
        <span className="ro-panel-badge">{vnd(detail.totals.laborAmount)}</span>
      </div>

      {detail.laborItems.length === 0 ? (
        <p className="ro-empty-inline">Chưa ghi công việc thực hiện trên phiếu này.</p>
      ) : (
        <div className="ro-table-wrap" tabIndex={0} role="region" aria-label="Bảng công việc thực tế">
          <table className="ro-compact-table">
            <thead>
              <tr>
                <th>Công việc</th>
                <th className="ro-num">Số công</th>
                <th className="ro-num">Đơn giá</th>
                <th className="ro-num">Thành tiền</th>
                {!readOnly && <th className="ro-num">Thao tác</th>}
              </tr>
            </thead>
            <tbody>
              {detail.laborItems.map((item) => (
                <tr key={item.id}>
                  <td><b>{item.description}</b></td>
                  <td className="ro-num">{formatQuantity(item.quantity)} {item.unit}</td>
                  <td className="ro-num">{vnd(item.unitPrice)}</td>
                  <td className="ro-num"><b>{vnd(item.lineTotal)}</b></td>
                  {!readOnly && (
                    <td className="ro-num">
                      <div className="ro-row-actions">
                        <button type="button" className="ro-btn-ghost" disabled={disabled || !!editing} onClick={() => edit(item)}>
                          Sửa
                        </button>
                        <button
                          type="button"
                          className="ro-btn-danger-ghost"
                          disabled={disabled || !!editing}
                          onClick={() => {
                            if (window.confirm(`Bỏ công việc “${item.description}” khỏi phiếu?`)) {
                              void run(() => removeLabor(detail.repairOrderId, item.id, detail.orderVersion));
                            }
                          }}
                        >
                          Bỏ
                        </button>
                      </div>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {!readOnly && (
        <form className="ro-inline-box" noValidate onSubmit={(event) => void submit(event)}>
          <fieldset disabled={disabled}>
            <legend>{editing ? 'Sửa công việc' : 'Thêm công việc'}</legend>
            {editing && !current ? (
              <p className="error" role="alert">Công việc này không còn trên phiếu.</p>
            ) : (
              stale && current && (
                <div className="intake-feedback" role="status">
                  <p>
                    Phiếu đã thay đổi. Công việc hiện tại là “{current.description}”, {formatQuantity(current.quantity)} {current.unit}, đơn giá {vnd(current.unitPrice)}.
                  </p>
                  <button
                    type="button"
                    className="ro-btn-secondary"
                    onClick={() => setEditing({ id: current.id, version: detail.orderVersion })}
                  >
                    Đã đối chiếu công việc
                  </button>
                </div>
              )
            )}

            <div className={`ro-labor-row-top ${showServicePicker ? '' : 'single'}`}>
              {showServicePicker && (
                <label>
                  Dịch vụ liên quan
                  <select
                    value={draft.serviceId}
                    onChange={(event) => {
                      const service = detail.requestedServices.find((item) => item.id === event.target.value);
                      setDraft((previous) => ({
                        ...previous,
                        serviceId: event.target.value,
                        description: service?.name ?? previous.description,
                        price: service ? String(service.referencePrice) : previous.price,
                      }));
                    }}
                  >
                    <option value="">Công việc phát sinh</option>
                    {detail.requestedServices.map((item) => (
                      <option value={item.id} key={item.id}>{item.name}</option>
                    ))}
                  </select>
                </label>
              )}
              <label>
                Mô tả công việc
                <input
                  value={draft.description}
                  maxLength={200}
                  required
                  placeholder="Ví dụ: Vệ sinh kim phun, kiểm tra phanh…"
                  aria-invalid={!!errors.description}
                  onChange={(event) => setDraft({ ...draft, description: event.target.value })}
                />
                {errors.description && <small className="error" role="alert">{errors.description}</small>}
              </label>
            </div>

            <div className="ro-labor-row-bottom">
              <label>
                Số công
                <input
                  inputMode="decimal"
                  value={draft.quantity}
                  maxLength={19}
                  required
                  aria-invalid={!!errors.quantity}
                  onChange={(event) => setDraft({ ...draft, quantity: event.target.value })}
                />
                {errors.quantity && <small className="error" role="alert">{errors.quantity}</small>}
              </label>
              <label>
                Đơn giá / công (đồng)
                <input
                  inputMode="decimal"
                  value={draft.price}
                  maxLength={16}
                  required
                  placeholder="Ví dụ: 50000"
                  aria-invalid={!!errors.price}
                  onChange={(event) => setDraft({ ...draft, price: event.target.value })}
                />
                {errors.price && <small className="error" role="alert">{errors.price}</small>}
              </label>
              <div className="ro-submit-group">
                {editing && (
                  <button type="button" className="ro-btn-secondary" onClick={reset}>
                    Hủy sửa
                  </button>
                )}
                <button type="submit" className="ro-btn-primary" disabled={stale || (!!editing && !current)}>
                  {editing ? 'Lưu công việc' : 'Ghi công việc'}
                </button>
              </div>
            </div>
          </fieldset>
        </form>
      )}
    </section>
  );
}
