import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { InMemoryWebStorage, UserManager, WebStorageStateStore, type UserManagerSettings } from 'oidc-client-ts';
import { useState } from 'react';
import { AuthProvider } from 'react-oidc-context';
import { RouterProvider } from 'react-router/dom';
import { ApiProvider } from './ApiProvider';
import type { AppConfig } from './config';
import { createRouter } from './routes';
import { ApiError } from '../api/errors';

function oidcSettings(config: AppConfig): UserManagerSettings {
  const origin = window.location.origin;
  return {
    authority: config.oidcAuthority,
    client_id: config.oidcClientId,
    redirect_uri: `${origin}/`,
    post_logout_redirect_uri: `${origin}/`,
    scope: 'openid profile email',
    // Tokens are kept in memory only (IMPLEMENTATION_PLAN.md §5.6): nothing readable from storage by injected
    // scripts. A reload re-authenticates silently through the identity provider's SSO session.
    userStore: new WebStorageStateStore({ store: new InMemoryWebStorage() }),
    automaticSilentRenew: true,
  };
}

function onSigninCallback(): void {
  // Drop ?code=&state= from the address bar after the redirect back from the identity provider.
  window.history.replaceState({}, document.title, window.location.pathname);
}

function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        staleTime: 15_000,
        refetchOnWindowFocus: false,
        // Client errors (401/403/404/422) will not fix themselves; retry only transient failures.
        retry: (failureCount, error) =>
          failureCount < 2 && !(error instanceof ApiError && error.status >= 400 && error.status < 500),
      },
    },
  });
}

export function App({ config }: { config: AppConfig }) {
  const [queryClient] = useState(createQueryClient);
  const [router] = useState(createRouter);
  const [userManager] = useState(() => new UserManager(oidcSettings(config)));
  return (
    <AuthProvider userManager={userManager} onSigninCallback={onSigninCallback}>
      <QueryClientProvider client={queryClient}>
        <ApiProvider baseUrl={config.apiBaseUrl} userManager={userManager}>
          <RouterProvider router={router} />
        </ApiProvider>
      </QueryClientProvider>
    </AuthProvider>
  );
}
