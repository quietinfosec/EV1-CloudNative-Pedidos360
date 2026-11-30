// Opt-in build only. Replace the public placeholders before an approved demo.
export const environment = {
  production: false,
  apiBaseUrl: 'https://demo-api.example.invalid/api',
  rabbitmqAdminUrl: 'http://127.0.0.1:8083/admin',
  cognitoDemo: {
    hostedUiOrigin: 'https://demo-login.example.invalid'
  },
  oidc: {
    authority: 'https://demo-issuer.example.invalid/REPLACE_WITH_POOL_ID',
    clientId: 'REPLACE_WITH_PUBLIC_CLIENT_ID',
    redirectUri: 'http://localhost:4200/auth/callback',
    postLogoutRedirectUri: 'http://localhost:4200/home',
    scope: 'openid pedidos360/read',
    responseType: 'code'
  }
};
