import { useQuery } from '@tanstack/react-query';
import { useApi } from './api-context';
import type { Me } from '../api/types';

export const ADMIN_ROLE = 'agent-admin';

/** The caller as the backend sees it (tenant and roles come from the validated token, not from the browser). */
export function useMe() {
  const api = useApi();
  return useQuery<Me>({ queryKey: ['me'], queryFn: () => api.me(), staleTime: 5 * 60_000 });
}

export function isAdmin(me: Me | undefined): boolean {
  return me?.roles.includes(ADMIN_ROLE) ?? false;
}
