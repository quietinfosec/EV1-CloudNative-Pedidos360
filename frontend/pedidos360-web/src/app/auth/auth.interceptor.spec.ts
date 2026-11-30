import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../environments/environment.cognito-demo';
import { createAuthInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

const api = environment.apiBaseUrl;

describe('Cognito demo bearer routing', () => {
  let http: HttpClient;
  let controller: HttpTestingController;
  let token: string | null;

  beforeEach(() => {
    token = 'demo-access-token';
    TestBed.configureTestingModule({ providers: [
      provideHttpClient(withInterceptors([createAuthInterceptor(environment)])),
      provideHttpClientTesting(),
      { provide: AuthService, useValue: { getAccessToken: () => token } }
    ] });
    http = TestBed.inject(HttpClient);
    controller = TestBed.inject(HttpTestingController);
  });

  afterEach(() => controller.verify());

  it('attaches the access token for a GET within the stage base', () => {
    http.get(`${api}/productos?limit=1`).subscribe();
    const request = controller.expectOne(`${api}/productos?limit=1`);
    expect(request.request.headers.get('Authorization')).toBe('Bearer demo-access-token');
    request.flush([]);
  });

  it('does not attach a token when no valid access token is available', () => {
    token = null;
    http.get(`${api}/productos`).subscribe();
    const request = controller.expectOne(`${api}/productos`);
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush([]);
  });

  it.each([
    ['GET', `${api}-other/productos`],
    ['GET', 'https://demo-api.example.invalid.other.invalid/api/productos'],
    ['GET', 'http://demo-api.example.invalid/api/productos'],
    ['GET', environment.rabbitmqAdminUrl],
    ['POST', `${api}/pedidos`]
  ])('does not attach the demo token to %s %s', (method, url) => {
    http.request(method, url).subscribe();
    const request = controller.expectOne({ method, url });
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush(null);
  });
});
