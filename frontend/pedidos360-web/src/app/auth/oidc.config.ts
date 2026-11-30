import { UserManagerSettings, WebStorageStateStore } from 'oidc-client-ts';
import { environment } from '../../environments/environment';
import { EnvironmentProfile } from '../../environments/environment-profile';

export function oidcSettings(profile: EnvironmentProfile = environment): UserManagerSettings {
  return {
    authority: profile.oidc.authority,
    client_id: profile.oidc.clientId,
    redirect_uri: profile.oidc.redirectUri,
    post_logout_redirect_uri: profile.oidc.postLogoutRedirectUri,
    response_type: profile.oidc.responseType,
    scope: profile.oidc.scope,
    disablePKCE: false,
    loadUserInfo: !profile.cognitoDemo,
    automaticSilentRenew: false,
    monitorSession: false,
    userStore: new WebStorageStateStore({ store: window.localStorage })
  };
}

export function cognitoLogoutUrl(profile: EnvironmentProfile): URL | null {
  if (!profile.cognitoDemo) {
    return null;
  }

  const url = new URL('/logout', profile.cognitoDemo.hostedUiOrigin);
  url.searchParams.set('client_id', profile.oidc.clientId);
  url.searchParams.set('logout_uri', profile.oidc.postLogoutRedirectUri);
  return url;
}
