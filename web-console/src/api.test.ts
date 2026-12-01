import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

const signinRedirect = vi.fn();
vi.mock('./auth', () => ({
  userManager: {
    getUser: vi.fn(async () => ({ access_token: 'access-token-123' })),
  },
  login: () => signinRedirect(),
}));

const { api, post, ApiError } = await import('./api');

function respond(status: number, body?: unknown) {
  const fetchMock = vi.fn(
    async () =>
      new Response(body === undefined ? null : JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
      }),
  );
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

describe('api', () => {
  beforeEach(() => signinRedirect.mockReset());
  afterEach(() => vi.unstubAllGlobals());

  it('sends the access token and parses JSON', async () => {
    const fetchMock = respond(200, [{ code: 'L1' }]);
    await expect(api('/api/lines')).resolves.toEqual([{ code: 'L1' }]);
    const headers = (fetchMock.mock.calls[0] as unknown as [string, RequestInit])[1].headers as Headers;
    expect(headers.get('Authorization')).toBe('Bearer access-token-123');
  });

  it('sends JSON bodies with a content type', async () => {
    const fetchMock = respond(201, { id: 7 });
    await post('/api/trips', { trainNumber: 'IC-1' });
    const init = (fetchMock.mock.calls[0] as unknown as [string, RequestInit])[1];
    expect(init.method).toBe('POST');
    expect(init.body).toBe('{"trainNumber":"IC-1"}');
    expect((init.headers as Headers).get('Content-Type')).toBe('application/json');
  });

  it('shows the problem detail of a rejected request', async () => {
    respond(409, { title: 'Conflict', detail: 'Train IC-1 is already assigned to trip 42' });
    await expect(post('/api/trips', {})).rejects.toThrow('Train IC-1 is already assigned to trip 42');
  });

  it('uses the gateway fallback message when a service is down', async () => {
    respond(503, { status: 503, service: 'dispatch-service', message: 'dispatch-service is temporarily unavailable.' });
    await expect(api('/api/trips')).rejects.toThrow('dispatch-service is temporarily unavailable.');
  });

  it('falls back to a readable message without a body', async () => {
    respond(403);
    const error = await api('/api/stations').catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as InstanceType<typeof ApiError>).status).toBe(403);
    expect((error as Error).message).toBe('You are not allowed to do this.');
  });

  it('starts a new login when the session is gone', async () => {
    respond(401);
    await expect(api('/api/lines')).rejects.toThrow(/session has expired/);
    expect(signinRedirect).toHaveBeenCalledOnce();
  });

  it('returns nothing for 204 No Content', async () => {
    respond(204);
    await expect(api('/api/stations/X', { method: 'DELETE' })).resolves.toBeUndefined();
  });
});
