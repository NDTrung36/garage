import { useEffect, useMemo, useState } from 'react';
import { listRepairOrders, type RepairOrderListItem, type RepairOrderPageData } from './repairApi';
import './repair.css';

type ListProps = { onNavigate: (path: string) => void };

const STATUS_OPTIONS = [
  { value: 'IN_PROGRESS', label: 'Đang sửa' },
  { value: 'COMPLETED', label: 'Đã chốt' },
  { value: '', label: 'Tất cả' },
] as const;

export function RepairOrdersPage({ onNavigate }: ListProps) {
  const [data, setData] = useState<RepairOrderPageData | null>(null);
  const [status, setStatus] = useState('IN_PROGRESS');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [reloadIndex, setReloadIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  function filter(value: string) {
    setStatus(value);
    setPage(0);
  }

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setData(null);
    setError('');
    void listRepairOrders(status, page, controller.signal)
      .then((result) => {
        if (controller.signal.aborted) return;
        setData(result);
      })
      .catch((cause) => {
        if (!controller.signal.aborted) {
          setError(cause instanceof Error ? cause.message : 'Không tải được danh sách phiếu.');
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [status, page, reloadIndex]);

  const orders = data?.items ?? [];
  const visibleOrders = useMemo(() => {
    const keyword = query.trim().toLowerCase();
    if (!keyword) return orders;
    return orders.filter((order) => {
      const haystack = [
        `#${order.repairOrderId}`,
        order.repairOrderId,
        order.bookingCode,
        order.contactName,
        order.contactPhone,
        order.plate,
      ]
        .join(' ')
        .toLowerCase();
      return haystack.includes(keyword);
    });
  }, [orders, query]);

  return (
    <div className="repair-orders-page">
      <section className="ro-list-header">
        <div className="ro-list-header-title">
          <p className="eyebrow">TIẾP NHẬN & SỬA CHỮA</p>
          <h1>Phiếu sửa chữa</h1>
          <p className="muted">Chọn phiếu để ghi công việc, xuất/hoàn phụ tùng và chốt hóa đơn.</p>
        </div>
        <div className="ro-list-header-actions">
          <button type="button" className="ro-btn-secondary" onClick={() => setReloadIndex((value) => value + 1)} disabled={loading}>
            {loading ? 'Đang tải…' : 'Làm mới'}
          </button>
          <button type="button" className="ro-btn-primary" onClick={() => onNavigate('/staff/walk-ins')}>
            + Tiếp nhận tại gara
          </button>
        </div>
      </section>

      <div className="repair-order-toolbar card">
        <div className="ro-segmented" role="group" aria-label="Lọc trạng thái phiếu">
          {STATUS_OPTIONS.map((option) => (
            <button
              key={option.value || 'ALL'}
              type="button"
              aria-pressed={status === option.value}
              onClick={() => filter(option.value)}
            >
              {option.label}
            </button>
          ))}
        </div>

        <div className="ro-toolbar-right">
          <input
            type="search"
            className="ro-search-input"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Tìm mã phiếu, biển số, SĐT, tên khách…"
            aria-label="Tìm phiếu sửa chữa"
          />
          <span className="ro-count-badge">
            {query.trim() ? `${visibleOrders.length}/${orders.length}` : `${data?.totalElements ?? 0}`} phiếu
          </span>
        </div>
      </div>

      {error && (
        <div className="inventory-error-panel" role="alert">
          <span>{error}</span>
          <button type="button" className="outline" onClick={() => setReloadIndex((value) => value + 1)}>
            Thử lại
          </button>
        </div>
      )}

      <div className="inventory-table-card card">
        {loading ? (
          <div className="inventory-loading">Đang tải danh sách phiếu…</div>
        ) : error ? null : !visibleOrders.length ? (
          <div className="inventory-empty">
            <b>{query.trim() ? 'Không tìm thấy phiếu khớp từ khóa' : 'Chưa có phiếu phù hợp'}</b>
            <span>
              {query.trim()
                ? 'Thử xóa từ khóa tìm kiếm hoặc chuyển sang bộ lọc Tất cả.'
                : 'Phiếu được tạo khi tiếp nhận lịch hẹn hoặc khách đến trực tiếp tại gara.'}
            </span>
          </div>
        ) : (
          <div className="ro-list-table-wrap" tabIndex={0} role="region" aria-label="Danh sách phiếu sửa chữa">
            <table className="ro-list-table">
              <thead>
                <tr>
                  <th>Phiếu / lịch hẹn</th>
                  <th>Khách hàng</th>
                  <th>Xe</th>
                  <th>Tiếp nhận</th>
                  <th>Trạng thái</th>
                  <th aria-label="Thao tác" />
                </tr>
              </thead>
              <tbody>
                {visibleOrders.map((order) => (
                  <RepairOrderRow
                    key={order.repairOrderId}
                    order={order}
                    onOpen={() => onNavigate(`/staff/repair-orders/${order.repairOrderId}`)}
                  />
                ))}
              </tbody>
            </table>
          </div>
        )}

        {data && (data.totalPages > 1 || page > 0) && (
          <div className="inventory-pager">
            <span>
              Trang {page + 1} / {Math.max(data.totalPages, 1)} · {data.totalElements} phiếu
            </span>
            <button type="button" className="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>
              Trước
            </button>
            <button type="button" className="outline" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>
              Tiếp
            </button>
          </div>
        )}
      </div>
    </div>
  );
}

function RepairOrderRow({ order, onOpen }: { order: RepairOrderListItem; onOpen: () => void }) {
  const completed = order.status === 'COMPLETED';
  return (
    <tr
      className="repair-order-row"
      onClick={onOpen}
      tabIndex={0}
      onKeyDown={(event) => {
        if (event.target === event.currentTarget && (event.key === 'Enter' || event.key === ' ')) {
          event.preventDefault();
          onOpen();
        }
      }}
    >
      <td>
        <div className="ro-cell-stack">
          <div className="ro-cell-inline">
            <b className="ro-tabular">Phiếu #{order.repairOrderId}</b>
            <span className="ro-source-tag">{order.bookingSource === 'WALK_IN' ? 'Tại gara' : 'Đặt lịch'}</span>
          </div>
          <small className="ro-tabular">{order.bookingCode}</small>
        </div>
      </td>
      <td>
        <div className="ro-cell-stack">
          <b>{order.contactName}</b>
          <small className="ro-tabular">{order.contactPhone}</small>
        </div>
      </td>
      <td>
        <div className="ro-cell-inline">
          <span className="ro-plate">{order.plate}</span>
          <small>{vehicleName(order.vehicleType)}</small>
        </div>
      </td>
      <td className="ro-tabular">{formatTime(order.receivedAt)}</td>
      <td>
        <span className={`ro-pill ${completed ? 'ro-pill-complete' : 'ro-pill-active'}`}>
          {!completed && <span className="ro-status-dot" aria-hidden="true" />}
          {completed ? 'Đã chốt' : 'Đang sửa'}
        </span>
      </td>
      <td className="ro-num">
        <button
          type="button"
          className="ro-btn-ghost"
          onClick={(event) => {
            event.stopPropagation();
            onOpen();
          }}
        >
          {completed ? 'Xem phiếu →' : 'Xử lý →'}
        </button>
      </td>
    </tr>
  );
}

function vehicleName(type: string) {
  return type === 'CAR' ? 'Ô tô' : 'Xe máy';
}

function formatTime(value: string) {
  return new Intl.DateTimeFormat('vi-VN', {
    timeZone: 'Asia/Ho_Chi_Minh',
    dateStyle: 'short',
    timeStyle: 'short',
  }).format(new Date(value));
}
