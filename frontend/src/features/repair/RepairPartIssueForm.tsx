import { useState } from 'react';
import type { FormEvent } from 'react';
import type { Part } from '../part/types';
import { formatQuantity } from '../inventory/types';

type Props = { parts: Part[]; disabled: boolean; onSubmit: (payload: { partId: string; quantity: string }) => boolean };
const quantityPattern = /^(?:0|[1-9]\d{0,14})(?:\.\d{1,3})?$/;

export function RepairPartIssueForm({ parts, disabled, onSubmit }: Props) {
  const [partId, setPartId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [error, setError] = useState('');
  const selected = parts.find((part) => part.id === partId);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    if (!selected) { setError('Chọn phụ tùng muốn xuất.'); return; }
    const value = quantity.trim();
    if (!quantityPattern.test(value) || !/[1-9]/.test(value)) {
      setError('Số lượng phải lớn hơn 0 và có tối đa 3 chữ số thập phân.');
      return;
    }
    if (onSubmit({ partId, quantity: value })) setQuantity('');
  }

  return (
    <form onSubmit={submit} className="ro-compact-stock-form">
      <div className="ro-stock-row">
        <label>
          Phụ tùng
          <select value={partId} onChange={(event) => setPartId(event.target.value)} required disabled={disabled || parts.length === 0}>
            <option value="">Chọn phụ tùng phù hợp</option>
            {parts.map((part) => (
              <option key={part.id} value={part.id}>
                {part.code} · {part.name} · tồn {formatQuantity(part.stockQuantity)} {part.unit}
              </option>
            ))}
          </select>
        </label>
        <label>
          Số lượng xuất
          <input
            type="text"
            inputMode="decimal"
            value={quantity}
            onChange={(event) => setQuantity(event.target.value)}
            required
            disabled={disabled}
            placeholder="Ví dụ: 1"
          />
        </label>
        <button type="submit" className="ro-btn-primary" disabled={disabled || parts.length === 0}>
          Xuất phụ tùng
        </button>
      </div>
      {selected && (
        <p className="ro-stock-meta">
          <span>Đơn vị: <b>{selected.unit}</b></span>
          <span>Tồn kho: <b>{formatQuantity(selected.stockQuantity)} {selected.unit}</b></span>
        </p>
      )}
      {error && <p className="inventory-error" role="alert">{error}</p>}
      {!parts.length && <p className="ro-work-sub">Không có phụ tùng đang kinh doanh phù hợp với loại xe này.</p>}
    </form>
  );
}
