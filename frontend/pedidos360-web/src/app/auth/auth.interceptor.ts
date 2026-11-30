import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { environment } from '../../environments/environment';
import { EnvironmentProfile } from '../../environments/environment-profile';
import { AuthService } from './auth.service';

function matchesBase(requestUrl: string, baseUrl: string): boolean {
  try {
    const request = new URL(requestUrl, document.baseURI);
    const base = new URL(baseUrl, document.baseURI);
    const path = base.pathname.replace(/\/+$/, '');
    return request.origin === base.origin && !request.username && !request.password
      && (request.pathname === path || request.pathname.startsWith(`${path}/`));
  } catch {
    return false;
  }
}

export function createAuthInterceptor(profile: EnvironmentProfile): HttpInterceptorFn {
  return (request, next) => {
    const isAdmin = matchesBase(request.url, profile.rabbitmqAdminUrl);
    const isProtectedApi = profile.cognitoDemo
      ? request.method === 'GET' && !isAdmin && matchesBase(request.url, profile.apiBaseUrl)
      : isAdmin || matchesBase(request.url, profile.apiBaseUrl);
    if (!isProtectedApi) {
      return next(request);
    }

    const token = inject(AuthService).getAccessToken();
    return next(token ? request.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : request);
  };
}

export const authInterceptor = createAuthInterceptor(environment);
