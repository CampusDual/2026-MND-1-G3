import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { Injectable, signal } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';

/** Usuario con sesión iniciada, tal como lo devuelve /api/users. */
export interface SessionUser {
  username: string;
  roles: string[];
  clinicaId?: number;
}

/**
 * Servicio de autenticación mínimo con Basic Auth contra el backend.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly usersPath: string = '/api/users';
  private readonly sessionStorageKey: string = 'vetcontrol.authHeader';
  private readonly authenticatedSignal = signal<boolean>(false);
  private readonly authHeaderSignal = signal<string>('');
  private readonly errorMessageSignal = signal<string>('');
  private readonly userStorageKey: string = 'vetcontrol.user';
  private readonly userSignal = signal<SessionUser | null>(null);
  /** Usuario conectado; null si no hay sesión. */
  readonly user = this.userSignal.asReadonly();

  constructor(private readonly http: HttpClient) {
    const storedAuthHeader = sessionStorage.getItem(this.sessionStorageKey);
    this.authHeaderSignal.set(storedAuthHeader ?? '');
    this.authenticatedSignal.set(Boolean(storedAuthHeader));
    this.userSignal.set(this.readStoredUser());
  }

  isAuthenticated(): boolean {
    return this.authenticatedSignal();
  }

  getErrorMessage(): string {
    return this.errorMessageSignal();
  }

  login(username: string, password: string): Observable<boolean> {
    const normalizedUsername: string = username?.trim() ?? '';
    const normalizedPassword: string = password ?? '';

    if (!normalizedUsername || !normalizedPassword) {
      this.logout();
      return of(false);
    }

    const token: string = btoa(unescape(encodeURIComponent(`${normalizedUsername}:${normalizedPassword}`)));
    const authHeader: string = `Basic ${token}`;
    const headers: HttpHeaders = new HttpHeaders({ Authorization: authHeader });

    this.errorMessageSignal.set('');

    return this.http.get<SessionUser[]>(this.usersPath, { headers }).pipe(
      map((users: SessionUser[]) => {
        const found: SessionUser | undefined = users?.find((user: SessionUser) => user.username === normalizedUsername);
        const sessionUser: SessionUser = {
          username: normalizedUsername,
          roles: found?.roles ?? [],
          clinicaId: found?.clinicaId ?? 1
        };
        this.userSignal.set(sessionUser);
        sessionStorage.setItem(this.userStorageKey, JSON.stringify(sessionUser));
        this.authHeaderSignal.set(authHeader);
        this.authenticatedSignal.set(true);
        sessionStorage.setItem(this.sessionStorageKey, authHeader);
        return true;
      }),
      catchError((error: HttpErrorResponse) => {
        this.logout();
        if (error.status === 401 || error.status === 403) {
          this.errorMessageSignal.set('Credenciales incorrectas.');
        } else if (error.status === 0) {
          this.errorMessageSignal.set('No se puede conectar con el backend.');
        } else {
          this.errorMessageSignal.set('Error inesperado durante la autenticación.');
        }
        return of(false);
      })
    );
  }

  logout(): void {
    this.authHeaderSignal.set('');
    this.authenticatedSignal.set(false);
    this.errorMessageSignal.set('');
    sessionStorage.removeItem(this.sessionStorageKey);
    this.userSignal.set(null);
    sessionStorage.removeItem(this.userStorageKey);
  }

  getAuthHeader(): string {
    return this.authHeaderSignal();
  }

  /**
   * Recupera el usuario guardado en la sesión del navegador.
   *
   * @returns el usuario, o null si no existe o el valor guardado no es válido
   */
  private readStoredUser(): SessionUser | null {
    const stored: string | null = sessionStorage.getItem(this.userStorageKey);
    if (!stored) {
      return null;
    }
    try {
      const parsed: SessionUser = JSON.parse(stored) as SessionUser;
      return typeof parsed.username === 'string' && Array.isArray(parsed.roles) ? parsed : null;
    } catch {
      return null;
    }
  }
}