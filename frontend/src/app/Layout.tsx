import { useAuth } from 'react-oidc-context';
import { NavLink, Outlet } from 'react-router';
import { isAdmin, useMe } from './session';

export function Layout() {
  const auth = useAuth();
  const me = useMe();
  const admin = isAdmin(me.data);
  return (
    <div className="shell">
      <header className="topbar">
        <NavLink to="/chat" className="brand">
          <img src="/favicon.svg" alt="" width={24} height={24} />
          <span>Swagger AI Agent</span>
        </NavLink>
        <nav className="nav" aria-label="Main">
          <NavLink to="/chat">Chat</NavLink>
          {admin && (
            <>
              <NavLink to="/admin/capabilities">Capabilities</NavLink>
              <NavLink to="/admin/services">Services</NavLink>
            </>
          )}
        </nav>
        <div className="user">
          {me.data && (
            <span className="muted" title={me.data.roles.join(', ')}>
              {auth.user?.profile.preferred_username ?? me.data.username} · {me.data.tenant}
            </span>
          )}
          <button type="button" className="btn ghost" onClick={() => void auth.signoutRedirect()}>
            Sign out
          </button>
        </div>
      </header>
      <main className="content">
        <Outlet />
      </main>
    </div>
  );
}
