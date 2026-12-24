// Every call to the Spring Boot API goes through this file.

const TOKEN_KEY = 'stockflow.token';

export const tokenStorage = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

/**
 * Sends a request to /api/<path>, adds the JWT if we have one, and returns the parsed JSON.
 * Throws an Error whose message comes from the server's ApiError response,
 * plus a fieldErrors object for validation errors.
 */
async function request(path, { method = 'GET', body } = {}) {
  const headers = { 'Content-Type': 'application/json' };
  const token = tokenStorage.get();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  const response = await fetch(`/api${path}`, {
    method,
    headers,
    body: body ? JSON.stringify(body) : undefined,
  });

  if (response.status === 204) {
    return null;
  }

  const data = await response.json().catch(() => null);

  if (!response.ok) {
    // Token expired or invalid: clear it and send the user back to the login page
    if (response.status === 401 && token) {
      tokenStorage.clear();
      if (window.location.pathname !== '/login') {
        window.location.assign('/login');
      }
    }
    const error = new Error(data?.message ?? 'Something went wrong. Please try again.');
    error.fieldErrors = data?.fieldErrors ?? {};
    throw error;
  }

  return data;
}

export const api = {
  // Authentication
  login: (credentials) => request('/auth/login', { method: 'POST', body: credentials }),
  register: (details) => request('/auth/register', { method: 'POST', body: details }),
  getProfile: () => request('/auth/me'),

  // Products
  getProducts: (search = '') => request(`/products${search ? `?search=${encodeURIComponent(search)}` : ''}`),
  createProduct: (product) => request('/products', { method: 'POST', body: product }),
  updateProduct: (id, product) => request(`/products/${id}`, { method: 'PUT', body: product }),
  deleteProduct: (id) => request(`/products/${id}`, { method: 'DELETE' }),

  // Holds: units kept for you for a few minutes while you build an order (like seats in a ticket booking)
  getHolds: () => request('/reservations'),
  holdProduct: (productId, quantity) => request('/reservations', { method: 'POST', body: { productId, quantity } }),
  releaseHold: (productId) => request(`/reservations/${productId}`, { method: 'DELETE' }),
  releaseAllHolds: () => request('/reservations', { method: 'DELETE' }),

  // Orders
  getOrders: () => request('/orders'),
  placeOrder: (items) => request('/orders', { method: 'POST', body: { items } }),
  cancelOrder: (id) => request(`/orders/${id}/cancel`, { method: 'POST' }),
  updateOrderStatus: (id, status) => request(`/orders/${id}/status`, { method: 'PATCH', body: { status } }),

  // Dashboard
  getDashboard: () => request('/dashboard'),
};
