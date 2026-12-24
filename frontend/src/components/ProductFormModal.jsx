import { useState } from 'react';
import { api } from '../api/client';
import Modal from './Modal';

const EMPTY_PRODUCT = { sku: '', name: '', category: '', price: '', stockQuantity: '' };

/** Create a new product, or edit one when `product` is passed in. */
export default function ProductFormModal({ product, categories, onClose, onSaved }) {
  const isEdit = Boolean(product);
  const [form, setForm] = useState(product ?? EMPTY_PRODUCT);
  const [error, setError] = useState('');
  const [fieldErrors, setFieldErrors] = useState({});
  const [saving, setSaving] = useState(false);

  const handleChange = (event) => setForm({ ...form, [event.target.name]: event.target.value });

  const handleSubmit = async (event) => {
    event.preventDefault();
    setSaving(true);
    setError('');
    setFieldErrors({});

    const payload = {
      sku: form.sku,
      name: form.name,
      category: form.category,
      price: Number(form.price),
      stockQuantity: Number(form.stockQuantity),
      // The server refuses the save if orders or holds changed the product since this form was opened
      version: isEdit ? product.version : undefined,
    };

    try {
      const saved = isEdit
        ? await api.updateProduct(product.id, payload)
        : await api.createProduct(payload);
      onSaved(saved);
    } catch (err) {
      setError(err.message);
      setFieldErrors(err.fieldErrors);
      setSaving(false);
    }
  };

  // Small helper so each input shows its own server-side validation message
  const fieldError = (name) => fieldErrors[name] && <small className="field-error">{fieldErrors[name]}</small>;

  return (
    <Modal
      title={isEdit ? `Edit ${product.name}` : 'Add product'}
      onClose={onClose}
      footer={
        <>
          <button type="button" className="btn btn-secondary" onClick={onClose}>Cancel</button>
          <button type="submit" form="product-form" className="btn btn-primary" disabled={saving}>
            {saving ? 'Saving…' : isEdit ? 'Save changes' : 'Add product'}
          </button>
        </>
      }
    >
      <form id="product-form" className="form" onSubmit={handleSubmit}>
        {error && <div className="alert alert-error">{error}</div>}

        <div className="form-row">
          <label className="field">
            <span>SKU</span>
            <input name="sku" value={form.sku} onChange={handleChange} placeholder="SHO-RUN-010" required autoFocus />
            {fieldError('sku')}
          </label>
          <label className="field">
            <span>Category</span>
            <input name="category" value={form.category} onChange={handleChange} list="category-options" required />
            <datalist id="category-options">
              {categories.map((category) => <option key={category} value={category} />)}
            </datalist>
            {fieldError('category')}
          </label>
        </div>

        <label className="field">
          <span>Name</span>
          <input name="name" value={form.name} onChange={handleChange} required />
          {fieldError('name')}
        </label>

        <div className="form-row">
          <label className="field">
            <span>Price (₹)</span>
            <input name="price" type="number" min="0.01" step="0.01" value={form.price} onChange={handleChange} required />
            {fieldError('price')}
          </label>
          <label className="field">
            <span>Units available</span>
            <input name="stockQuantity" type="number" min="0" step="1" value={form.stockQuantity} onChange={handleChange} required />
            {fieldError('stockQuantity')}
            {product?.heldQuantity > 0 && (
              <small className="hint">Not counting {product.heldQuantity} on hold in customers' carts</small>
            )}
          </label>
        </div>
      </form>
    </Modal>
  );
}
