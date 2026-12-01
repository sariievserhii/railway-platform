import { login, userManager } from './auth';

/** A failed API call, with a message fit to show the user. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

const FALLBACK_MESSAGES: Record<number, string> = {
  400: 'The request was not valid.',
  403: 'You are not allowed to do this.',
  404: 'Not found.',
  409: 'This conflicts with the current state. Reload and try again.',
  412: 'Someone else changed this in the meantime. Reload and try again.',
  413: 'The request is too large.',
  429: 'Too many requests. Wait a moment and try again.',
  503: 'The service is temporarily unavailable. Try again shortly.',
};

/**
 * Calls the railway API on the same origin (through the edge and the gateway) with the user's access token.
 * Errors are RFC 9457 problem details ({@code detail}/{@code title}); the gateway's fallback uses {@code message}.
 * A 401 means the login is gone: a new login is started.
 */
export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const user = await userManager.getUser();
  const headers = new Headers(init.headers);
  headers.set('Accept', 'application/json');
  if (user) {
    headers.set('Authorization', `Bearer ${user.access_token}`);
  }
  if (init.body !== undefined) {
    headers.set('Content-Type', 'application/json');
  }
  const response = await fetch(path, { ...init, headers });
  if (response.status === 401) {
    await login();
    throw new ApiError(401, 'Your session has expired. Signing in again…');
  }
  if (!response.ok) {
    throw new ApiError(response.status, await errorMessage(response));
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const problem = (await response.json()) as { detail?: string; title?: string; message?: string };
    const text = problem.detail ?? problem.message ?? problem.title;
    if (text) {
      return text;
    }
  } catch {
    // not JSON: fall back to a generic message
  }
  return FALLBACK_MESSAGES[response.status] ?? `Request failed (HTTP ${response.status}).`;
}

export const get = <T>(path: string) => api<T>(path);
export const post = <T>(path: string, body?: unknown) =>
  api<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) });
export const patch = <T>(path: string, body?: unknown) =>
  api<T>(path, { method: 'PATCH', body: body === undefined ? undefined : JSON.stringify(body) });

export function errorText(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}
