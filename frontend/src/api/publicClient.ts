export class PublicApiError extends Error {
  constructor(message: string, readonly status: number, readonly code?: string, readonly retryAfterMs?: number) {
    super(message);
  }
}

function parseRetryAfterMs(header: string | null): number | undefined {
  if (!header) return undefined;
  const seconds = Number(header.trim());
  if (Number.isFinite(seconds) && seconds > 0) return Math.ceil(seconds * 1000);
  const dateMs = Date.parse(header);
  if (Number.isFinite(dateMs) && dateMs > Date.now()) return dateMs - Date.now();
  return undefined;
}

export async function publicApi<T>(path: string, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers);
  if (init.body) headers.set('Content-Type', 'application/json');
  const response = await fetch(`/api${path}`, {
    ...init,
    headers,
    credentials: 'omit',
    cache: 'no-store',
  });
  if (!response.ok) {
    const error = await response.json().catch(() => null) as { message?: string; code?: string } | null;
    throw new PublicApiError(
      error?.message ?? 'Không thể hoàn tất yêu cầu.',
      response.status,
      error?.code,
      parseRetryAfterMs(response.headers.get('Retry-After')),
    );
  }
  try {
    return await response.json() as T;
  } catch (cause) {
    if (init.signal?.aborted) throw cause;
    throw new PublicApiError('Không đọc được phản hồi. Vui lòng thử lại.', response.status, 'INVALID_PUBLIC_RESPONSE');
  }
}
