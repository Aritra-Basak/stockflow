const currencyFormatter = new Intl.NumberFormat('en-IN', {
  style: 'currency',
  currency: 'INR',
  maximumFractionDigits: 2,
});

const dateFormatter = new Intl.DateTimeFormat('en-IN', {
  dateStyle: 'medium',
  timeStyle: 'short',
});

export const formatCurrency = (amount) => currencyFormatter.format(amount ?? 0);

export const formatDate = (isoDate) => dateFormatter.format(new Date(isoDate));

// "PLACED" -> "Placed"
export const formatStatus = (status) => status.charAt(0) + status.slice(1).toLowerCase();
