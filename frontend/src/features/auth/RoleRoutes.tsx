import { Navigate, Outlet } from 'react-router-dom';
import { useIsAdmin } from './authStore';

// Telas só de ADMIN: associado cai na tela de contas (a API também nega com 403).
export function RequireAdmin() {
  const isAdmin = useIsAdmin();
  return isAdmin ? <Outlet /> : <Navigate to="/accounts" replace />;
}

export function HomeRedirect() {
  const isAdmin = useIsAdmin();
  return <Navigate to={isAdmin ? '/associates' : '/accounts'} replace />;
}
