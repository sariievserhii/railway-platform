import type { TripStatus } from './types';

export type Role = 'ADMIN' | 'OPERATOR' | 'DISPATCHER' | 'VIEWER';
const ROLES: readonly Role[] = ['ADMIN', 'OPERATOR', 'DISPATCHER', 'VIEWER'];

/** What the signed-in user may change. Mirrors the services' rules, which enforce them on every request. */
export interface Permissions {
  /** stations and lines: OPERATOR or ADMIN */
  manageNetwork: boolean;
  /** trains and trips: DISPATCHER or ADMIN */
  dispatch: boolean;
}

export function permissionsFor(roles: readonly Role[]): Permissions {
  const has = (role: Role) => roles.includes(role);
  return {
    manageNetwork: has('OPERATOR') || has('ADMIN'),
    dispatch: has('DISPATCHER') || has('ADMIN'),
  };
}

export type TripAction = 'depart' | 'position' | 'delay' | 'arrive' | 'cancel';

/** Actions the dispatch service accepts in each trip state (see Trip.java). */
export function tripActions(status: TripStatus): TripAction[] {
  switch (status) {
    case 'SCHEDULED':
      return ['depart', 'delay', 'cancel'];
    case 'DEPARTED':
      return ['position', 'delay', 'arrive', 'cancel'];
    default:
      return [];
  }
}

export interface Identity {
  username: string;
  roles: Role[];
}

/**
 * Reads who the user is from Keycloak's access token: {@code preferred_username} and the {@code roles} claim the
 * realm maps realm roles into. Only for display and for hiding actions; the services verify the token itself.
 */
export function identityFromAccessToken(accessToken: string): Identity {
  const payload = accessToken.split('.')[1];
  if (!payload) {
    return { username: 'unknown', roles: [] };
  }
  try {
    const json = new TextDecoder().decode(
      Uint8Array.from(atob(payload.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0)),
    );
    const claims = JSON.parse(json) as { preferred_username?: unknown; roles?: unknown };
    const roles = Array.isArray(claims.roles)
      ? claims.roles.filter((r): r is Role => ROLES.includes(r as Role))
      : [];
    const username = typeof claims.preferred_username === 'string' ? claims.preferred_username : 'unknown';
    return { username, roles };
  } catch {
    return { username: 'unknown', roles: [] };
  }
}
