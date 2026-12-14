import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { AuthSession, LoginRequest, LoginResponse } from '../models/auth.models';

const STORAGE_KEY = 'antigravity_jwt_session';

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = window.location.port === '4200' ? 'http://localhost:8080' : '';

  private readonly sessionSignal = signal<AuthSession | null>(this.loadStoredSession());

  readonly session = this.sessionSignal.asReadonly();
  readonly isAuthenticated = computed(() => this.sessionSignal() !== null);
  readonly username = computed(() => this.sessionSignal()?.username ?? '');
  readonly role = computed(() => this.sessionSignal()?.role ?? '');
  readonly isAdmin = computed(() => this.sessionSignal()?.role.toLowerCase() === 'admin');
  readonly token = computed(() => this.sessionSignal()?.token ?? null);

  async login(username: string, password: string): Promise<AuthSession> {
    const payload: LoginRequest = { username: username.trim(), password };
    const response = await firstValueFrom(
      this.http.post<LoginResponse>(`${this.apiBaseUrl}/api/auth/login`, payload)
    );

    const session: AuthSession = {
      token: response.token,
      username: response.username,
      role: response.role,
      expiresAt: response.expiresAt
    };

    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
    this.sessionSignal.set(session);
    return session;
  }

  logout(): void {
    sessionStorage.removeItem(STORAGE_KEY);
    this.sessionSignal.set(null);
  }

  private loadStoredSession(): AuthSession | null {
    try {
      const raw = sessionStorage.getItem(STORAGE_KEY);
      if (!raw) {
        return null;
      }
      const parsed = JSON.parse(raw) as AuthSession;
      if (!parsed.token || !parsed.expiresAt || Date.parse(parsed.expiresAt) <= Date.now()) {
        sessionStorage.removeItem(STORAGE_KEY);
        return null;
      }
      return parsed;
    } catch {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
  }
}
