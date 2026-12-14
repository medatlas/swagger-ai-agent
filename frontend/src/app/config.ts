/**
 * Runtime configuration. Containers write `window.__ENV__` from environment variables at start-up
 * (docker/40-env-config.sh), so one image serves every environment; `npm run dev` falls back to Vite env files.
 */
export interface AppConfig {
  readonly apiBaseUrl: string;
  readonly oidcAuthority: string;
  readonly oidcClientId: string;
}

interface RuntimeEnv {
  API_BASE_URL?: string;
  OIDC_AUTHORITY?: string;
  OIDC_CLIENT_ID?: string;
}

declare global {
  interface Window {
    __ENV__?: RuntimeEnv;
  }
}

function pick(runtime: string | undefined, buildTime: string | undefined, name: string): string {
  const value = runtime?.trim() ? runtime : buildTime;
  if (!value) {
    throw new Error(`Missing configuration value ${name}`);
  }
  return value;
}

export function loadConfig(env: RuntimeEnv = window.__ENV__ ?? {}): AppConfig {
  return {
    apiBaseUrl: pick(env.API_BASE_URL, import.meta.env.VITE_API_BASE_URL, 'API_BASE_URL').replace(/\/+$/, ''),
    oidcAuthority: pick(env.OIDC_AUTHORITY, import.meta.env.VITE_OIDC_AUTHORITY, 'OIDC_AUTHORITY'),
    oidcClientId: pick(env.OIDC_CLIENT_ID, import.meta.env.VITE_OIDC_CLIENT_ID, 'OIDC_CLIENT_ID'),
  };
}
