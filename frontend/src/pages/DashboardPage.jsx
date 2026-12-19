import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import StatusBadge from '../components/StatusBadge';
import { useNewOrders } from '../orders/NewOrdersContext';
import { formatCurrency, formatDate } from '../utils/format';

export default function DashboardPage() {
  const { user, isAdmin } = useAuth();
  const { isNew, newCount, latestOrderKey } = useNewOrders();
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState('');

  // Reload when the admin's order tracker sees a new order, so the numbers stay current
  useEffect(() => {
    api.getDashboard().then(setSummary).catch((err) => setError(err.message));
  }, [latestOrderKey]);

  if (error) return <div className="alert alert-error">{error}</div>;
  if (!summary) return <div className="page-loader">Loading dashboard…</div>;

  // Admins see store-wide numbers, customers see their own
  const stats = [
    { label: 'Products', value: summary.totalProducts },
    { label: 'Low stock', value: summary.lowStockProducts, warn: summary.lowStockProducts > 0 },
    { label: isAdmin ? 'Total orders' : 'My orders', value: summary.totalOrders, note: `${summary.openOrders} open` },
    { label: isAdmin ? 'Order value' : 'Total spent', value: formatCurrency(summary.orderValue), note: 'Excludes cancelled' },
  ];

  return (
    <div className="stack">
      <p className="muted">Welcome back, {user.fullName}. Here is where things stand today.</p>

      <div className="stat-grid">
        {stats.map((stat) => (
          <div key={stat.label} className="card stat-card">
            <span className="stat-label">{stat.label}</span>
            <span className={`stat-value ${stat.warn ? 'text-warn' : ''}`}>{stat.value}</span>
            {stat.note && <span className="stat-note">{stat.note}</span>}
          </div>
        ))}
      </div>

      <div className="two-col">
        <section className="card">
          <div className="card-header">
            <h2>Recent orders{newCount > 0 && <span className="new-tag">{newCount} new</span>}</h2>
            <Link to="/orders" className="link">View all</Link>
          </div>
          {summary.recentOrders.length === 0 ? (
            <p className="empty">No orders yet.</p>
          ) : (
            <table className="table">
              <thead>
                <tr>
                  <th>Order</th>
                  {isAdmin && <th>Customer</th>}
                  <th>Date</th>
                  <th className="num">Total</th>
                  <th>Status</th>
                </tr>
              </thead>
              <tbody>
                {summary.recentOrders.map((order) => (
                  <tr key={order.id} className={isNew(order) ? 'row-new' : undefined}>
                    <td className="strong">
                      #{order.id}
                      {isNew(order) && <span className="new-tag">New</span>}
                    </td>
                    {isAdmin && <td>{order.customerName}</td>}
                    <td className="muted">{formatDate(order.createdAt)}</td>
                    <td className="num">{formatCurrency(order.totalAmount)}</td>
                    <td><StatusBadge status={order.status} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>

        <section className="card">
          <div className="card-header">
            <h2>Low stock</h2>
            <Link to="/products" className="link">Products</Link>
          </div>
          {summary.lowStockItems.length === 0 ? (
            <p className="empty">All products are well stocked.</p>
          ) : (
            <ul className="list">
              {summary.lowStockItems.map((product) => (
                <li key={product.id}>
                  <div>
                    <div className="strong">{product.name}</div>
                    <div className="muted small">{product.sku}</div>
                  </div>
                  <span className="pill-warn">{product.stockQuantity} left</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}
