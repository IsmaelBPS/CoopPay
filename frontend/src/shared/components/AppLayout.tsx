import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuthStore, useIsAdmin } from '../../features/auth/authStore';
import { UserMenu } from '../../features/auth/UserMenu';

const ICON_PATHS = {
  users:
    '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 19c0-3.3 2.9-5 6.5-5s6.5 1.7 6.5 5M16 4.8a3.5 3.5 0 010 6.4M18 14.3c2 .6 3.5 2 3.5 4.7"/>',
  userplus:
    '<circle cx="9" cy="8" r="3.5"/><path d="M2.5 19c0-3.3 2.9-5 6.5-5s6.5 1.7 6.5 5M19 8v6M16 11h6"/>',
  card: '<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 10h18M7 15h4"/>',
  list: '<path d="M8 6h12M8 12h12M8 18h12M4 6h.01M4 12h.01M4 18h.01"/>',
  logout: '<path d="M15 4h3a2 2 0 012 2v12a2 2 0 01-2 2h-3M10 8l-4 4 4 4M6 12h10"/>',
} as const;

function Icon({ name }: { name: keyof typeof ICON_PATHS }) {
  return (
    <svg
      className="coop-icon"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      dangerouslySetInnerHTML={{ __html: ICON_PATHS[name] }}
    />
  );
}

const NAV_ITEMS = [
  { to: '/associates/new', label: 'Novo cooperado', icon: 'userplus', adminOnly: true },
  { to: '/associates', label: 'Cooperados', icon: 'users', adminOnly: true },
  { to: '/accounts', label: 'Contas & Saldo', icon: 'card', adminOnly: false },
  { to: '/ledger', label: 'Extrato / Ledger', icon: 'list', adminOnly: false },
] as const;

const ROUTE_META: Record<string, { title: string; subtitle: string }> = {
  '/associates/new': {
    title: 'Novo cooperado',
    subtitle: 'Preencha os dados para cadastrar um cooperado no núcleo CoopPay',
  },
  '/associates': {
    title: 'Cooperados',
    subtitle: 'Consulta por ID, atualização e remoção no núcleo CoopPay',
  },
  '/accounts': {
    title: 'Contas & Saldo',
    subtitle: 'Visão de saldo cooperativo e operações financeiras com controle de concorrência',
  },
  '/ledger': {
    title: 'Extrato / Ledger',
    subtitle: 'Rastreabilidade contábil de créditos, débitos e transferências',
  },
  '/settings': {
    title: 'Configurações',
    subtitle: 'Perfil do cooperado, aparência e gerenciamento da sessão ativa',
  },
};

export function AppLayout() {
  const { pathname } = useLocation();
  const isAdmin = useIsAdmin();
  const meta = ROUTE_META[pathname] ?? ROUTE_META['/accounts'];
  const navItems = NAV_ITEMS.filter((item) => isAdmin || !item.adminOnly);
  const navigate = useNavigate();
  const logout = useAuthStore((state) => state.logout);
  const [menuOpen, setMenuOpen] = useState(false);

  useEffect(() => {
    setMenuOpen(false);
  }, [pathname]);

  useEffect(() => {
    if (!menuOpen) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false);
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [menuOpen]);

  return (
    <div className="coop-shell">
      <aside
        id="coop-sidebar"
        className={`coop-sidebar${menuOpen ? ' is-open' : ''}`}
        aria-label="Navegação principal"
      >
        <div className="coop-sidebar-head">
          <div className="coop-brand">
            <div className="coop-brand-mark" aria-hidden="true">
              C
            </div>
            <div>
              <div className="coop-brand-title">CoopPay</div>
              <span className="coop-brand-sub">Núcleo Financeiro</span>
            </div>
          </div>
          <button
            type="button"
            className="coop-sidebar-close"
            aria-label="Fechar menu"
            onClick={() => setMenuOpen(false)}
          >
            ✕
          </button>
        </div>

        <div className="coop-role-tag">{isAdmin ? 'Perfil: Administrador' : 'Perfil: Cooperado'}</div>

        <nav className="coop-nav">
          {navItems.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end
              className={({ isActive }) =>
                `coop-nav-link${isActive ? ' is-active' : ''}`
              }
            >
              <span className="coop-nav-link-inner">
                <Icon name={item.icon} />
                <span>{item.label}</span>
              </span>
            </NavLink>
          ))}
        </nav>

        <div className="coop-sidebar-foot">
          <button
            type="button"
            className="coop-sidebar-btn"
            onClick={() => {
              logout();
              navigate('/login', { replace: true });
            }}
          >
            <Icon name="logout" />
            Sair
          </button>
        </div>
      </aside>
      <button
        type="button"
        className="coop-scrim"
        aria-label="Fechar menu"
        hidden={!menuOpen}
        onClick={() => setMenuOpen(false)}
      />

      <div className="coop-main-column">
        <header className="coop-topbar">
          <button
            type="button"
            className="coop-menu-btn"
            aria-label="Abrir menu"
            aria-controls="coop-sidebar"
            aria-expanded={menuOpen}
            onClick={() => setMenuOpen(true)}
          >
            ☰
          </button>
          <div style={{ flex: 1, minWidth: 0 }}>
            <h1 className="coop-page-title">{meta.title}</h1>
            <p className="coop-page-subtitle">{meta.subtitle}</p>
          </div>
          <UserMenu />
        </header>

        <main className="coop-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
