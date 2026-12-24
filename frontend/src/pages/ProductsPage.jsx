import { useEffect, useState } from 'react';
import { api } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import ConfirmDialog from '../components/ConfirmDialog';
import { PlusIcon, SearchIcon } from '../components/Icons';
import ProductFormModal from '../components/ProductFormModal';
import { useToast } from '../components/Toast';
import { formatCurrency } from '../utils/format';

export default function ProductsPage() {
  const { isAdmin } = useAuth();
  const showToast = useToast();
  const [products, setProducts] = useState([]);
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  // undefined = form closed, null = adding a new product, object = editing that product
  const [editing, setEditing] = useState(undefined);
  const [deleting, setDeleting] = useState(null);

  const loadProducts = () =>
    api.getProducts(search)
      .then(setProducts)
      .catch((err) => setError(err.message))
      .finally(() => setLoading(false));

  // Search 300 ms after the user stops typing, instead of on every key press
  useEffect(() => {
    const timer = setTimeout(loadProducts, 300);
    return () => clearTimeout(timer);
  }, [search]);

  const categories = [...new Set(products.map((product) => product.category))].sort();

  const handleSaved = (saved) => {
    showToast(editing ? `${saved.name} updated` : `${saved.name} added`);
    setEditing(undefined);
    loadProducts();
  };

  const handleDelete = async () => {
    await api.deleteProduct(deleting.id);
    showToast(`${deleting.name} deleted`);
    loadProducts();
  };

  return (
    <div className="stack">
      <div className="toolbar">
        <div className="search">
          <SearchIcon />
          <input
            type="search"
            placeholder="Search by name or SKU"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            aria-label="Search products"
          />
        </div>
        {isAdmin && (
          <button type="button" className="btn btn-primary" onClick={() => setEditing(null)}>
            <PlusIcon /> Add product
          </button>
        )}
      </div>

      {error && <div className="alert alert-error">{error}</div>}

      <section className="card card-flush">
        {loading ? (
          <p className="empty">Loading products…</p>
        ) : products.length === 0 ? (
          <p className="empty">No products match “{search}”.</p>
        ) : (
          <table className="table">
            <thead>
              <tr>
                <th>SKU</th>
                <th>Product</th>
                <th>Category</th>
                <th className="num">Price</th>
                <th className="num">Available</th>
                {isAdmin && <th className="actions-col" aria-label="Actions" />}
              </tr>
            </thead>
            <tbody>
              {products.map((product) => (
                <tr key={product.id}>
                  <td className="mono muted">{product.sku}</td>
                  <td className="strong">{product.name}</td>
                  <td>{product.category}</td>
                  <td className="num">{formatCurrency(product.price)}</td>
                  <td className="num">
                    {product.lowStock
                      ? <span className="pill-warn">{product.stockQuantity} · Low</span>
                      : product.stockQuantity}
                    {product.heldQuantity > 0 && (
                      <span className="muted small block">{product.heldQuantity} on hold</span>
                    )}
                  </td>
                  {isAdmin && (
                    <td className="actions-col">
                      <button type="button" className="btn btn-ghost" onClick={() => setEditing(product)}>Edit</button>
                      <button type="button" className="btn btn-ghost text-danger" onClick={() => setDeleting(product)}>Delete</button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      {editing !== undefined && (
        <ProductFormModal
          product={editing}
          categories={categories}
          onClose={() => setEditing(undefined)}
          onSaved={handleSaved}
        />
      )}

      {deleting && (
        <ConfirmDialog
          title="Delete product"
          message={`Delete ${deleting.name} (${deleting.sku})? This cannot be undone.`}
          confirmLabel="Delete"
          onConfirm={handleDelete}
          onClose={() => setDeleting(null)}
        />
      )}
    </div>
  );
}
