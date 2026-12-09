import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, switchMap, throwError } from 'rxjs';
import { API_BASE } from '../api.config';
import { AuthService, SKIP_BEARER } from './auth.service';

function withBearer(req: HttpRequest<unknown>, token: string | null): HttpRequest<unknown> {
  return token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
}

export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (req.context.get(SKIP_BEARER) || !req.url.startsWith(API_BASE)) {
    return next(req);
  }
  const auth = inject(AuthService);
  return next(withBearer(req, auth.storage.accessToken())).pipe(
    catchError((err: unknown) => {
      const is401 = err instanceof HttpErrorResponse && err.status === 401;
      if (!is401 || !auth.storage.refreshToken()) {
        return throwError(() => err);
      }
      return auth.refresh().pipe(
        catchError(refreshErr => {
          auth.sessionExpired();
          return throwError(() => refreshErr);
        }),
        switchMap(newToken => next(withBearer(req, newToken)))
      );
    })
  );
};
