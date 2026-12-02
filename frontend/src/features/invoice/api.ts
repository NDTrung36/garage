import { api, ApiError } from '../../api/client';
import type { InvoicePageData, InvoiceDetail, InvoicePaymentMethod, InvoicePaymentResponse } from './types';

export function listInvoices(paymentStatus: string, page: number, signal?: AbortSignal, size: number = 10) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  if (paymentStatus) params.set('paymentStatus', paymentStatus);
  return api<InvoicePageData>(`/staff/invoices?${params.toString()}`, { signal });
}

export function getInvoice(id: string, signal?: AbortSignal) {
  return api<InvoiceDetail>(`/staff/invoices/${encodeURIComponent(id)}`, { signal });
}

export function markInvoicePaid(id: string, key: string, expectedVersion: number, paymentMethod: InvoicePaymentMethod) {
  return api<InvoicePaymentResponse>(`/staff/invoices/${encodeURIComponent(id)}/mark-paid`, {
    method: 'POST', headers: { 'Idempotency-Key': key }, body: JSON.stringify({ expectedVersion, paymentMethod }),
  });
}

export function resetInvoicePayment(id: string, key: string, expectedVersion: number, reason: string) {
  return api<InvoicePaymentResponse>(`/admin/invoices/${encodeURIComponent(id)}/reset-payment`, {
    method: 'POST', headers: { 'Idempotency-Key': key }, body: JSON.stringify({ expectedVersion, reason }),
  });
}

export async function downloadInvoicePdf(id: string, fallbackCode: string) {
  const response = await fetch(`/api/staff/invoices/${encodeURIComponent(id)}/pdf`, {
    credentials: 'include',
    cache: 'no-store',
  });
  if (!response.ok) {
    const data: { message?: string; code?: string } = await response.json().catch(() => ({})) ?? {};
    if (response.status === 401) {
      window.dispatchEvent(new Event('garage:unauthorized'));
    }
    throw new ApiError(
      data.message ?? data.code ?? 'Không xuất được file PDF hóa đơn.',
      response.status,
      data.code,
    );
  }
  const blob = await response.blob();
  const filename = parsePdfFilename(response.headers.get('Content-Disposition')) ?? `hoa-don-${fallbackCode}.pdf`;
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function parsePdfFilename(header: string | null): string | null {
  if (!header) return null;
  const match = header.match(/filename="?([A-Za-z0-9._-]+)"?/i);
  return match ? match[1] : null;
}
