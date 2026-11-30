export interface EnvironmentProfile {
  production: boolean;
  apiBaseUrl: string;
  rabbitmqAdminUrl: string;
  cognitoDemo?: { hostedUiOrigin: string };
  oidc: {
    authority: string;
    clientId: string;
    redirectUri: string;
    postLogoutRedirectUri: string;
    scope: string;
    responseType: string;
  };
}
