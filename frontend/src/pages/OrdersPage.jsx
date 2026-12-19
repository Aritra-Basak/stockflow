import { useEffect, useState } from 'react';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { PlusIcon } from '../components/Icons';
import NewOrderModal from '../components/NewOrderModal';
import OrderDetailsModal from '../components/OrderDetailsModal';
import StatusBadge from '../components/StatusBadge';
import { useToast } from '../components/Toast';
import { useNewOrders } from '../orders/NewOrdersContext';
import { formatCurrency, formatDate, formatStatus } from '../utils/format';

const FILTERS = ['ALL', 'PLACED', 'SHIPPED', 'DELIVERED', 'CANCELLED'];

export default function OrdersPage() {
  const { isAdmin } = useAuth();
  const showToast = useToast();
  const { orders: polledOrders, isNew, newCount, markSeen, markAllSeen, refresh } = useNewOrders();
  const [orders, setOrders] = useState([]);
  const [filter, setFilter] = useState('ALL');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [creating, setCreating] = useState(false);
  const [viewing, setViewing] = useState(null);

  // Admins share the list with the new-order tracker, so its count and highlights stay in sync
  const loadOrders = () =>
    (isAdmin ? refresh() : api.getOrders())
      .then(setOrders)
      .catch((err) => setError(err.message))
      .finally(() => setLoading(false));

  useEffect(() => {
    loadOrders();
  }, []);

  // Show orders that arrive while the page is open
  useEffect(() => {
    if (isAdmin && polledOrders) {
      setOrders(polledOrders);
      setLoading(false);
    }
  }, [isAdmin, polledOrders]);

  const openOrder = (order) => {
    markSeen(order);
    setViewing(order);
  };

  const visibleOrders = filter === 'ALL' ? orders : orders.filter((order) => order.status === filter);
  const countFor = (status) => (status === 'ALL' ? orders.length : orders.filter((order) => order.status === status).length);

  const handlePlaced = (order) => {
    setCreating(false);
    showToast(`Order #${order.id} placed`);
    loadOrders();
  };

  const handleUpdated = (order, message) => {
    setViewing(null);
    showToast(message);
    loadOrders();
  };

  return (
    <div className="stack">
      <div className="toolbar">
        <div className="tabs" role="tablist">
          {FILTERS.map((status) => (
            <button
              key={status}
              type="button"
              role="tab"
              aria-selected={filter === status}
              className={`tab ${filter === status ? 'active' : ''}`}
              onClick={() => setFilter(status)}
            >
              {status === 'ALL' ? 'All' : formatStatus(status)}
              <span className="tab-count">{countFor(status)}</span>
            </button>
          ))}
        </div>
        <div className="toolbar-actions">
          {newCount > 0 && (
            <button type="button" className="btn btn-secondary" onClick={markAllSeen}>
              Mark all as seen
            </button>
          )}
          <button type="button" className="btn btn-primary" onClick={() => setCreating(true)}>
            <PlusIcon /> New order
          </button>
        </div>
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <section className="card card-flush">
        {loading ? (
          <p className="empty">Loading orders…</p>
        ) : visibleOrders.length === 0 ? (
          <p className="empty">No orders here yet.</p>
        ) : (
          <table className="table table-clickable">
            <thead>
              <tr>
                <th>Order</th>
                {isAdmin && <th>Customer</th>}
                <th>Placed on</th>
                <th>Items</th>
                <th className="num">Total</th>
                <th>Status</th>
              </tr>
            </thead>
            <tbody>
              {visibleOrders.map((order) => {
                const fresh = isNew(order);
                return (
                  <tr key={order.id} className={fresh ? 'row-new' : undefined} onClick={() => openOrder(order)} tabIndex={0}
                      onKeyDown={(event) => event.key === 'Enter' && openOrder(order)}>
                    <td className="strong">
                      #{order.id}
                      {fresh && <span className="new-tag">New</span>}
                    </td>
                    {isAdmin && <td>{order.customerName}</td>}
                    <td className="muted">{formatDate(order.createdAt)}</td>
                    <td className="muted">
                      {order.items.map((item) => item.productName).join(', ')}
                    </td>
                    <td className="num">{formatCurrency(order.totalAmount)}</td>
                    <td><StatusBadge status={order.status} /></td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </section>

      {creating && <NewOrderModal onClose={() => setCreating(false)} onPlaced={handlePlaced} />}
      {viewing && <OrderDetailsModal order={viewing} onClose={() => setViewing(null)} onUpdated={handleUpdated} />}
    </div>
  );
}
