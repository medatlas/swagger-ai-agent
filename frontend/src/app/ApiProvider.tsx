import { useState, type ReactNode } from 'react';
import type { UserManager } from 'oidc-client-ts';
import { ApiClient } from '../api/client';
import { ApiContext } from './api-context';

/** Provides one ApiClient that reads the current (silently renewed) access token for every request. */
export function ApiProvider({ baseUrl, userManager, children }: {
  baseUrl: string;
  userManager: UserManager;
  children: ReactNode;
}) {
  const [client] = useState(
    () => new ApiClient(baseUrl, async () => (await userManager.getUser())?.access_token),
  );
  return <ApiContext value={client}>{children}</ApiContext>;
}
