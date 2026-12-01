import { UserManager, WebStorageStateStore } from 'oidc-client-ts';
import { identityFromAccessToken, type Identity } from './permissions';

const origin = window.location.origin;

/**
 * Keycloak login for the realm's public "railway-web" client: authorization code flow with PKCE. Passwords and the
 * TOTP second factor are entered on Keycloak's own page, never in this app. Access tokens (5 min) are renewed with
 * the refresh token before they expire.
 */
export const userManager = new UserManager({
  authority: `${origin}/auth/realms/railway`,
  client_id: 'railway-web',
  redirect_uri: `${origin}/`,
  post_logout_redirect_uri: `${origin}/`,
  response_type: 'code',
  scope: 'openid',
  automaticSilentRenew: true,
  // tokens live in this tab only and are gone when it closes; the strict Content-Security-Policy (no inline or
  // third-party scripts) is what keeps other code from reading them
  userStore: new WebStorageStateStore({ store: window.sessionStorage }),
});

/** Only a section of this app (#trips) may be restored after login: nothing that could point elsewhere. */
const SECTION = /^#[a-z]{1,32}$/;

/**
 * Sends the browser to Keycloak's login page. The section the user was on travels along in the OIDC state, so they
 * come back to it (Keycloak returns to the fixed redirect URI, which carries no #section).
 */
export function login(): Promise<void> {
  const section = SECTION.test(window.location.hash) ? window.location.hash : undefined;
  return userManager.signinRedirect({ state: section });
}

/**
 * Finishes a login that Keycloak just redirected back from, or reuses the current one. Without a valid login it
 * starts one (redirect to Keycloak) and returns null.
 */
export async function startSession(): Promise<Identity | null> {
  const params = new URLSearchParams(window.location.search);
  if (params.has('code') && params.has('state')) {
    const user = await userManager.signinRedirectCallback();
    const section = typeof user.state === 'string' && SECTION.test(user.state) ? user.state : '';
    // drop the one-time code and state from the address bar and history; back to the section they came from
    window.history.replaceState({}, document.title, window.location.pathname + section);
    return identityFromAccessToken(user.access_token);
  }
  const user = await userManager.getUser();
  if (user && !user.expired) {
    return identityFromAccessToken(user.access_token);
  }
  await login();
  return null;
}

export function signOut(): Promise<void> {
  return userManager.signoutRedirect();
}
