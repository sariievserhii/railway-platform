import { describe, expect, it } from 'vitest';
import { identityFromAccessToken, permissionsFor, tripActions } from './permissions';

function token(claims: object): string {
  // base64url of the UTF-8 bytes (btoa alone only accepts Latin-1 characters)
  const encode = (o: object) =>
    btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(o))))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '');
  return `${encode({ alg: 'RS256' })}.${encode(claims)}.signature`;
}

describe('permissionsFor mirrors the services rules', () => {
  it.each([
    [['VIEWER'], { manageNetwork: false, dispatch: false }],
    [['OPERATOR'], { manageNetwork: true, dispatch: false }],
    [['DISPATCHER'], { manageNetwork: false, dispatch: true }],
    [['ADMIN'], { manageNetwork: true, dispatch: true }],
    [[], { manageNetwork: false, dispatch: false }],
  ] as const)('%j -> %j', (roles, expected) => {
    expect(permissionsFor(roles)).toEqual(expected);
  });
});

describe('tripActions mirrors Trip state rules', () => {
  it('scheduled trips can depart, be delayed or cancelled', () => {
    expect(tripActions('SCHEDULED')).toEqual(['depart', 'delay', 'cancel']);
  });
  it('departed trips report positions, delays, arrival or cancellation', () => {
    expect(tripActions('DEPARTED')).toEqual(['position', 'delay', 'arrive', 'cancel']);
  });
  it('finished trips allow nothing', () => {
    expect(tripActions('ARRIVED')).toEqual([]);
    expect(tripActions('CANCELLED')).toEqual([]);
  });
});

describe('identityFromAccessToken', () => {
  it('reads the username and the known realm roles', () => {
    const identity = identityFromAccessToken(
      token({ preferred_username: 'dispatcher', roles: ['DISPATCHER', 'offline_access', 'uma_authorization'] }),
    );
    expect(identity).toEqual({ username: 'dispatcher', roles: ['DISPATCHER'] });
  });

  it('handles UTF-8 usernames', () => {
    expect(identityFromAccessToken(token({ preferred_username: 'željko', roles: [] })).username).toBe('željko');
  });

  it('never throws on a malformed token', () => {
    expect(identityFromAccessToken('not-a-jwt')).toEqual({ username: 'unknown', roles: [] });
    expect(identityFromAccessToken('a.%%%.c')).toEqual({ username: 'unknown', roles: [] });
  });
});
