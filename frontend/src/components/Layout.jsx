import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { useNewOrders } from '../orders/NewOrdersContext';
import { BoxIcon, CartIcon, DashboardIcon, LogoMark, LogoutIcon } from './Icons';

const NAV_ITEMS = [
  { to: '/dashboard', label: 'Dashboard', icon: <DashboardIcon /> },
  { to: '/products', label: 'Products', icon: <BoxIcon /> },
  { to: '/orders', label: 'Orders', icon: <CartIcon /> },
];

/** The frame around every logged-in page: sidebar navigation, top bar and the page itself. */
export default function Layout() {
  const { user, isAdmin, logout } = useAuth();
  const { newCount } = useNewOrders();
  const { pathname } = useLocation();
  const pageTitle = NAV_ITEMS.find((item) => item.to === pathname)?.label ?? '';
  const initials = user.fullName.split(' ').map((part) => part[0]).slice(0, 2).join('').toUpperCase();

  return (
    <div className="shell">
      <aside className="sidebar">
        <div className="brand">
          <LogoMark />
          <span>StockFlow</span>
        </div>

        <nav className="nav">
          {NAV_ITEMS.map((item) => (
            <NavLink key={item.to} to={item.to} className="nav-link">
              {item.icon}
              <span>{item.label}</span>
              {item.to === '/orders' && newCount > 0 && (
                <span className="nav-badge" aria-label={`${newCount} new orders`}>{newCount}</span>
              )}
            </NavLink>
          ))}
        </nav>

        <button type="button" className="nav-link logout" onClick={logout}>
          <LogoutIcon />
          <span>Log out</span>
        </button>
      </aside>

      <div className="main">
        <header className="topbar">
          <h1>{pageTitle}</h1>
          <div className="user-chip">
            <div className="avatar">{initials}</div>
            <div>
              <div className="user-name">{user.fullName}</div>
              <div className="user-role">{isAdmin ? 'Administrator' : 'Customer'}</div>
            </div>
          </div>
        </header>

        <main className="content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
