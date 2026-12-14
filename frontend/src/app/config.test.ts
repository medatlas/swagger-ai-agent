import { afterEach, describe, expect, it, vi } from 'vitest';
import { loadConfig } from './config';

describe('loadConfig', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  it('prefers runtime values over build-time values and trims trailing slashes', () => {
    const config = loadConfig({ API_BASE_URL: 'https://agent.example.com/api/', OIDC_AUTHORITY: 'https://sso', OIDC_CLIENT_ID: 'web' });
    expect(config).toEqual({ apiBaseUrl: 'https://agent.example.com/api', oidcAuthority: 'https://sso', oidcClientId: 'web' });
  });

  it('falls back to build-time values when runtime values are blank', () => {
    vi.stubEnv('VITE_API_BASE_URL', '/api');
    vi.stubEnv('VITE_OIDC_AUTHORITY', 'http://localhost:8180/realms/agent-fabric');
    vi.stubEnv('VITE_OIDC_CLIENT_ID', 'agent-web');
    expect(loadConfig({ API_BASE_URL: ' ' }).apiBaseUrl).toBe('/api');
  });

  it('fails fast when a value is missing everywhere', () => {
    vi.stubEnv('VITE_OIDC_CLIENT_ID', '');
    expect(() => loadConfig({ API_BASE_URL: '/api', OIDC_AUTHORITY: 'https://sso' })).toThrow('OIDC_CLIENT_ID');
  });
});
