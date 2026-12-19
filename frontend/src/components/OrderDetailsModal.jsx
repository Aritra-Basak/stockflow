import { useState } from 'react';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { formatCurrency, formatDate } from '../utils/format';
import Modal from './Modal';
import StatusBadge from './StatusBadge';

/** Shows an order's lines and the actions allowed for its current status and the user's role. */
export default function OrderDetailsModal({ order, onClose, onUpdated }) {
  const { isAdmin } = useAuth();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const runAction = async (action, successMessage) => {
    setBusy(true);
    setError('');
    try {
      onUpdated(await action(), successMessage);
    } catch (err) {
      setError(err.message);
      setBusy(false);
    }
  };

  const cancel = () => runAction(() => api.cancelOrder(order.id), `Order #${order.id} cancelled`);
  const ship = () => runAction(() => api.updateOrderStatus(order.id, 'SHIPPED'), `Order #${order.id} marked as shipped`);
  const deliver = () => runAction(() => api.updateOrderStatus(order.id, 'DELIVERED'), `Order #${order.id} marked as delivered`);

  return (
    <Modal
      title={`Order #${order.id}`}
      width={640}
      onClose={onClose}
      footer={
        <>
          {order.status === 'PLACED' && (
            <button type="button" className="btn btn-danger-outline" onClick={cancel} disabled={busy}>Cancel order</button>
          )}
          {isAdmin && order.status === 'PLACED' && (
            <button type="button" className="btn btn-primary" onClick={ship} disabled={busy}>Mark as shipped</button>
          )}
          {isAdmin && order.status === 'SHIPPED' && (
            <button type="button" className="btn btn-primary" onClick={deliver} disabled={busy}>Mark as delivered</button>
          )}
          <button type="button" className="btn btn-secondary" onClick={onClose}>Close</button>
        </>
      }
    >
      {error && <div className="alert alert-error">{error}</div>}

      <dl className="details">
        <div><dt>Status</dt><dd><StatusBadge status={order.status} /></dd></div>
        <div><dt>Placed on</dt><dd>{formatDate(order.createdAt)}</dd></div>
        <div><dt>Customer</dt><dd>{order.customerName}<span className="muted small block">{order.customerEmail}</span></dd></div>
      </dl>

      <table className="table">
        <thead>
          <tr>
            <th>Product</th>
            <th className="num">Qty</th>
            <th className="num">Unit price</th>
            <th className="num">Line total</th>
          </tr>
        </thead>
        <tbody>
          {order.items.map((item) => (
            <tr key={item.productId}>
              <td>
                <div className="strong">{item.productName}</div>
                <div className="muted small mono">{item.sku}</div>
              </td>
              <td className="num">{item.quantity}</td>
              <td className="num">{formatCurrency(item.unitPrice)}</td>
              <td className="num">{formatCurrency(item.lineTotal)}</td>
            </tr>
          ))}
        </tbody>
        <tfoot>
          <tr>
            <td colSpan={3} className="num strong">Total</td>
            <td className="num strong">{formatCurrency(order.totalAmount)}</td>
          </tr>
        </tfoot>
      </table>
    </Modal>
  );
}
