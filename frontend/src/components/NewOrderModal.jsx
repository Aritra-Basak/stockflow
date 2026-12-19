import { useEffect, useState } from 'react';
import { api } from '../api/client';
import { formatCurrency } from '../utils/format';
import Modal from './Modal';

/** Build an order line by line (product + quantity), then place it. */
export default function NewOrderModal({ onClose, onPlaced }) {
  const [products, setProducts] = useState([]);
  const [lines, setLines] = useState([]); // [{ product, quantity }]
  const [selectedId, setSelectedId] = useState('');
  const [quantity, setQuantity] = useState(1);
  const [error, setError] = useState('');
  const [placing, setPlacing] = useState(false);

  useEffect(() => {
    api.getProducts()
      .then((all) => setProducts(all.filter((product) => product.stockQuantity > 0)))
      .catch((err) => setError(err.message));
  }, []);

  const selected = products.find((product) => product.id === Number(selectedId));
  const alreadyInOrder = lines.find((line) => line.product.id === selected?.id)?.quantity ?? 0;
  const total = lines.reduce((sum, line) => sum + line.product.price * line.quantity, 0);

  const addLine = () => {
    if (!selected) return;
    if (alreadyInOrder + quantity > selected.stockQuantity) {
      setError(`Only ${selected.stockQuantity} units of ${selected.name} are available.`);
      return;
    }
    setError('');
    // Adding a product that is already in the order increases its quantity
    setLines(alreadyInOrder
      ? lines.map((line) => line.product.id === selected.id ? { ...line, quantity: line.quantity + quantity } : line)
      : [...lines, { product: selected, quantity }]);
    setSelectedId('');
    setQuantity(1);
  };

  const removeLine = (productId) => setLines(lines.filter((line) => line.product.id !== productId));

  const placeOrder = async () => {
    setPlacing(true);
    setError('');
    try {
      const order = await api.placeOrder(lines.map((line) => ({ productId: line.product.id, quantity: line.quantity })));
      onPlaced(order);
    } catch (err) {
      setError(err.message);
      setPlacing(false);
    }
  };

  return (
    <Modal
      title="New order"
      width={640}
      onClose={onClose}
      footer={
        <>
          <span className="order-total">Total <strong>{formatCurrency(total)}</strong></span>
          <button type="button" className="btn btn-secondary" onClick={onClose}>Cancel</button>
          <button type="button" className="btn btn-primary" onClick={placeOrder} disabled={lines.length === 0 || placing}>
            {placing ? 'Placing…' : 'Place order'}
          </button>
        </>
      }
    >
      {error && <div className="alert alert-error">{error}</div>}

      <div className="line-picker">
        <label className="field grow">
          <span>Product</span>
          <select value={selectedId} onChange={(event) => setSelectedId(event.target.value)}>
            <option value="">Select a product…</option>
            {products.map((product) => (
              <option key={product.id} value={product.id}>
                {product.name} · {formatCurrency(product.price)} · {product.stockQuantity} in stock
              </option>
            ))}
          </select>
        </label>
        <label className="field qty">
          <span>Qty</span>
          <input
            type="number"
            min="1"
            max={selected?.stockQuantity ?? 100}
            value={quantity}
            onChange={(event) => setQuantity(Math.max(1, Number(event.target.value)))}
          />
        </label>
        <button type="button" className="btn btn-secondary" onClick={addLine} disabled={!selected}>Add</button>
      </div>

      {lines.length === 0 ? (
        <p className="empty">Add at least one product to place an order.</p>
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
              <tr key={line.product.id}>
                <td className="strong">{line.product.name}</td>
                <td className="num">{line.quantity}</td>
                <td className="num">{formatCurrency(line.product.price)}</td>
                <td className="num">{formatCurrency(line.product.price * line.quantity)}</td>
                <td className="actions-col">
                  <button type="button" className="btn btn-ghost text-danger" onClick={() => removeLine(line.product.id)}>Remove</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </Modal>
  );
}
