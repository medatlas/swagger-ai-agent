import { useEffect, type ReactNode } from 'react';
import { hasAuthParams, useAuth } from 'react-oidc-context';
import { Outlet } from 'react-router';
import { isAdmin, useMe } from './session';
import { Landing } from '../components/Landing';
import { Spinner } from '../components/Spinner';
import { ErrorBanner } from '../components/ErrorBanner';

/** Redirects to sign-in when there is no session; the landing page is shown only if sign-in failed. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const auth = useAuth();
  const shouldRedirect = !auth.isLoading && !auth.isAuthenticated && !auth.activeNavigator && !auth.error
    && !hasAuthParams();

  // Go straight to the identity provider; with an SSO session this is a quick round trip.
  useEffect(() => {
    if (shouldRedirect) {
      void auth.signinRedirect();
    }
  }, [shouldRedirect, auth]);

  if (auth.isLoading || shouldRedirect) {
    return <Spinner label="Signing in…" fullPage />;
  }
  if (!auth.isAuthenticated) {
    return <Landing error={auth.error?.message} onSignIn={() => void auth.signinRedirect()} />;
  }
  return children;
}

/**
 * Hides admin screens from non-admins. This is only a usability guard: the backend enforces the
 * agent-admin role on every /api/v1/admin request.
 */
export function RequireAdmin() {
  const me = useMe();
  if (me.isPending) {
    return <Spinner label="Checking permissions…" />;
  }
  if (me.isError) {
    return <ErrorBanner error={me.error} />;
  }
  if (!isAdmin(me.data)) {
    return (
      <section className="page">
        <h1>Administrator access required</h1>
        <p className="muted">Your account does not have the agent-admin role.</p>
      </section>
    );
  }
  return <Outlet />;
}
