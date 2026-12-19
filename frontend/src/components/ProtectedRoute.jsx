import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';

/** Shows the child pages only to logged-in users; everyone else is sent to the login page. */
export default function ProtectedRoute() {
  const { user, checkingSession } = useAuth();

  if (checkingSession) {
    return <div className="page-loader">Loading…</div>;
  }
  return user ? <Outlet /> : <Navigate to="/login" replace />;
}
