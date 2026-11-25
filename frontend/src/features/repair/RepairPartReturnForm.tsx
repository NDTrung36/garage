import { useState } from 'react';
import type { FormEvent } from 'react';
import type { RepairPartItem, ReturnableIssue } from './partApi';
import { formatQuantity } from '../inventory/types';

type Props = {
  issues: ReturnableIssue[];
  partItems: RepairPartItem[];
  disabled: boolean;
  onSubmit: (payload: { originalIssueId: string; quantity: string }) => boolean;
};
const quantityPattern = /^(?:0|[1-9]\d{0,14})(?:\.\d{1,3})?$/;

export function RepairPartReturnForm({ issues, partItems, disabled, onSubmit }: Props) {
  const returnable = issues.filter((issue) => isPositive(issue.remainingQuantity));
  const [issueId, setIssueId] = useState('');
  const [quantity, setQuantity] = useState('');
  const [error, setError] = useState('');
  const selected = returnable.find((issue) => issue.id === issueId);
  const partItem = selected && partItems.find((item) => item.id === selected.repairItemId);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    if (!selected) { setError('Chọn lần xuất còn lượng có thể hoàn.'); return; }
    const value = quantity.trim();
    if (!quantityPattern.test(value) || !/[1-9]/.test(value)) {
      setError('Số lượng hoàn phải lớn hơn 0, tối đa 3 chữ số thập phân.');
      return;
    }
    if (decimalGreaterThan(value, selected.remainingQuantity)) {
      setError(`Lượng hoàn không được vượt ${selected.remainingQuantity}.`);
      return;
    }
    if (onSubmit({ originalIssueId: selected.id, quantity: value })) setQuantity('');
  }

  return (
    <form onSubmit={submit} className="ro-compact-stock-form">
      <div className="ro-stock-row">
        <label>
          Lần xuất gốc
          <select value={issueId} onChange={(event) => setIssueId(event.target.value)} required disabled={disabled || !returnable.length}>
            <option value="">Chọn lần xuất cần hoàn</option>
            {returnable.map((issue) => {
              const part = partItems.find((item) => item.id === issue.repairItemId);
              return (
                <option key={issue.id} value={issue.id}>
                  #{issue.id} · {part?.description ?? `Phụ tùng #${issue.partId}`} · còn {formatQuantity(issue.remainingQuantity)} {part?.unit ?? ''} · {formatTime(issue.createdAt)}
                </option>
              );
            })}
          </select>
        </label>
        <label>
          Số lượng hoàn
          <input
            type="text"
            inputMode="decimal"
            value={quantity}
            onChange={(event) => setQuantity(event.target.value)}
            required
            disabled={disabled || !returnable.length}
            placeholder="Ví dụ: 0.5"
          />
        </label>
        <button type="submit" className="ro-btn-secondary" disabled={disabled || !returnable.length}>
          Hoàn phụ tùng
        </button>
      </div>
      {selected && (
        <p className="ro-stock-meta">
          <span>Đã xuất: <b>{formatQuantity(selected.issuedQuantity)}</b></span>
          <span>Còn được hoàn: <b>{formatQuantity(selected.remainingQuantity)} {partItem?.unit ?? ''}</b></span>
        </p>
      )}
      {error && <p className="inventory-error" role="alert">{error}</p>}
    </form>
  );
}

function isPositive(value: string) { return /[1-9]/.test(value); }
function decimalGreaterThan(left: string, right: string) {
  return BigInt(left.replace('.', '').padEnd(left.split('.')[0].length + 3, '0'))
    > BigInt(right.replace('.', '').padEnd(right.split('.')[0].length + 3, '0'));
}
function formatTime(value: string) {
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh',
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(value));
}
