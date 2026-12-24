import { useCallback, useEffect, useState } from 'react';
import { api } from '../api/client';
import { formatCurrency } from '../utils/format';
import Modal from './Modal';

const EMPTY_CART = { items: [], expiresInSeconds: null, holdSeconds: 300 };

// 272 seconds -> "4:32"
const formatCountdown = (seconds) => `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;

// 300 -> "5 minutes", 90 -> "90 seconds"
const describeDuration = (seconds) => (seconds % 60 === 0
  ? `${seconds / 60} minute${seconds === 60 ? '' : 's'}`
  : `${seconds} seconds`);

/**
 * Build an order line by line, then place it. Works like booking cinema seats:
 * pressing Add holds the units on the server, so other customers cannot buy them while the timer runs.
 * Removing a line or closing the dialog gives the units back; so does letting the timer run out.
 */
export default function NewOrderModal({ onClose, onPlaced }) {
  const [products, setProducts] = useState([]);
  const [cart, setCart] = useState(EMPTY_CART);
  const [deadline, setDeadline] = useState(null); // when the hold ends, on this browser's clock
  const [now, setNow] = useState(Date.now());
  const [selectedId, setSelectedId] = useState('');
  const [quantity, setQuantity] = useState(1);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  // The server says how many seconds are left; counting from "now" here avoids trusting the browser's clock
  const applyCart = (next) => {
    setCart(next);
    setDeadline(next.expiresInSeconds == null ? null : Date.now() + next.expiresInSeconds * 1000);
    setNow(Date.now());
  };

  const loadProducts = useCallback(() => api.getProducts().then(setProducts).catch((err) => setError(err.message)), []);

  // Units this customer already holds (e.g. after a page reload) come back into the dialog
  useEffect(() => {
    loadProducts();
    api.getHolds().then(applyCart).catch((err) => setError(err.message));
  }, [loadProducts]);

  useEffect(() => {
    if (!deadline) return undefined;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [deadline]);

  const secondsLeft = deadline ? Math.max(0, Math.ceil((deadline - now) / 1000)) : null;
  const expired = secondsLeft === 0;

  // Time is up: give the units back now rather than waiting for the server's cleanup
  useEffect(() => {
    if (!expired) return;
    applyCart(EMPTY_CART);
    setError('Your hold expired, so the units went back on sale. Add them again if they are still available.');
    api.releaseAllHolds().catch(() => {}).finally(loadProducts);
  }, [expired, loadProducts]);

  const lines = cart.items;
  const heldByMe = (productId) => lines.find((line) => line.productId === productId)?.quantity ?? 0;
  const selected = products.find((product) => product.id === Number(selectedId));
  const total = lines.reduce((sum, line) => sum + line.unitPrice * line.quantity, 0);

  const addLine = async () => {
    if (!selected) return;
    if (quantity > selected.stockQuantity) {
      setError(`Only ${selected.stockQuantity} units of ${selected.name} are available right now.`);
      return;
    }
    setBusy(true);
    setError('');
    try {
      applyCart(await api.holdProduct(selected.id, quantity));
      setSelectedId('');
      setQuantity(1);
    } catch (err) {
      setError(err.message); // e.g. someone else held the last units a moment earlier
    } finally {
      setBusy(false);
      loadProducts();
    }
  };

  const removeLine = async (productId) => {
    setBusy(true);
    setError('');
    try {
      applyCart(await api.releaseHold(productId));
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
      loadProducts();
    }
  };

  const placeOrder = async () => {
    setBusy(true);
    setError('');
    try {
      const order = await api.placeOrder(lines.map((line) => ({ productId: line.productId, quantity: line.quantity })));
      onPlaced(order);
    } catch (err) {
      setError(err.message);
      setBusy(false);
    }
  };

  // Leaving without ordering frees the units for other customers straight away
  const close = () => {
    if (lines.length > 0) api.releaseAllHolds().catch(() => {});
    onClose();
  };

  const optionLabel = (product) => {
    const base = `${product.name} · ${formatCurrency(product.price)}`;
    if (product.stockQuantity > 0) return `${base} · ${product.stockQuantity} available`;
    const heldByOthers = product.heldQuantity - heldByMe(product.id);
    return heldByOthers > 0 ? `${base} · on hold for other customers` : `${base} · out of stock`;
  };

  return (
    <Modal
      title="New order"
      width={640}
      onClose={close}
      footer={
        <>
          <span className="order-total">Total <strong>{formatCurrency(total)}</strong></span>
          <button type="button" className="btn btn-secondary" onClick={close}>Cancel</button>
          <button type="button" className="btn btn-primary" onClick={placeOrder} disabled={lines.length === 0 || busy || expired}>
            {busy ? 'Please wait…' : 'Place order'}
          </button>
        </>
      }
    >
      {error && <div className="alert alert-error">{error}</div>}

      {lines.length > 0 && secondsLeft !== null && (
        <div className={`hold-banner ${secondsLeft <= 60 ? 'hold-banner-urgent' : ''}`}>
          <div>
            <div className="strong">These units are held for you</div>
            <div className="muted small">Other customers cannot buy them until the timer runs out.</div>
          </div>
          <span className="hold-timer" role="timer" aria-label={`${secondsLeft} seconds left`}>
            {formatCountdown(secondsLeft)}
          </span>
        </div>
      )}

      <div className="line-picker">
        <label className="field grow">
          <span>Product</span>
          <select value={selectedId} onChange={(event) => setSelectedId(event.target.value)}>
            <option value="">Select a product…</option>
            {products.map((product) => (
              <option key={product.id} value={product.id} disabled={product.stockQuantity === 0}>
                {optionLabel(product)}
              </option>
            ))}
          </select>
        </label>
        <label className="field qty">
          <span>Qty</span>
          <input
            type="number"
            min="1"
            max={selected?.stockQuantity || 100}
            value={quantity}
            onChange={(event) => setQuantity(Math.max(1, Number(event.target.value)))}
          />
        </label>
        <button type="button" className="btn btn-secondary" onClick={addLine} disabled={!selected || busy}>Add</button>
      </div>

      {lines.length === 0 ? (
        <p className="empty">
          Add at least one product to place an order.
          <span className="block small">Added units are held for you for {describeDuration(cart.holdSeconds)}.</span>
        </p>
      ) : (
        <table className="table">
          <thead>
            <tr>
              <th>Product</th>
              <th className="num">Qty</th>
              <th className="num">Unit price</th>
              <th className="num">Line total</th>
              <th className="actions-col" aria-label="Actions" />
            </tr>
          </thead>
          <tbody>
            {lines.map((line) => (
              <tr key={line.productId}>
                <td className="strong">{line.productName}</td>
                <td className="num">{line.quantity}</td>
                <td className="num">{formatCurrency(line.unitPrice)}</td>
                <td className="num">{formatCurrency(line.unitPrice * line.quantity)}</td>
                <td className="actions-col">
                  <button type="button" className="btn btn-ghost text-danger" onClick={() => removeLine(line.productId)} disabled={busy}>
                    Remove
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </Modal>
  );
}
