import { cognitoLogoutUrl, oidcSettings } from './oidc.config';
import { environment as demo } from '../../environments/environment.cognito-demo';
import { environment } from '../../environments/environment';

describe('OIDC configuration', () => {
  it('uses Authorization Code with the local IDaaS authority', () => {
    const settings = oidcSettings();

    expect(settings.authority).toBe(environment.oidc.authority);
    expect(settings.client_id).toBe(environment.oidc.clientId);
    expect(settings.redirect_uri).toBe(environment.oidc.redirectUri);
    expect(settings.response_type).toBe('code');
    expect(settings.scope).toContain('openid');
  });

  it('uses code with PKCE and the public Cognito reading scope', () => {
    const settings = oidcSettings(demo);

    expect(settings.authority).toBe(demo.oidc.authority);
    expect(settings.authority).not.toBe(demo.cognitoDemo.hostedUiOrigin);
    expect(settings.client_id).toBe(demo.oidc.clientId);
    expect(settings.client_secret).toBeUndefined();
    expect(settings.response_type).toBe('code');
    expect(settings.disablePKCE).toBe(false);
    expect(settings.scope).toBe('openid pedidos360/read');
    expect(settings.redirect_uri).toBe('http://localhost:4200/auth/callback');
  });

  it('builds the Cognito hosted logout URL without sending a token', () => {
    const url = cognitoLogoutUrl(demo)!;
    expect(url.origin).toBe(demo.cognitoDemo.hostedUiOrigin);
    expect(url.pathname).toBe('/logout');
    expect([...url.searchParams.entries()]).toEqual([
      ['client_id', demo.oidc.clientId],
      ['logout_uri', 'http://localhost:4200/home']
    ]);
    expect(cognitoLogoutUrl(environment)).toBeNull();
  });

  it('redirects logout back to the application', () => {
    const settings = oidcSettings();

    expect(settings.post_logout_redirect_uri).toBe(environment.oidc.postLogoutRedirectUri);
    expect(settings.automaticSilentRenew).toBe(false);
    expect(settings.monitorSession).toBe(false);
  });
});
