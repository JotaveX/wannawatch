import { DOCUMENT } from '@angular/common';
import { inject, Injectable, signal } from '@angular/core';
import { Observable, throwError } from 'rxjs';
import { GoogleConfig, LoginResponse } from '../api/models';
import { SocialApi } from '../api/social-api';
import { AuthStore } from './auth-store';

const PENDING_KEY = 'ww.google';
const AUTHORIZE_URL = 'https://accounts.google.com/o/oauth2/v2/auth';
/** Página para onde o Google volta (mesma do GoogleAuthController.CALLBACK_PATH no back). */
export const GOOGLE_CALLBACK_PATH = '/entrar/google';

/** O que fica guardado entre a ida ao Google e a volta. */
interface Pending {
  state: string;
  verifier: string;
  volta?: string;
}

/**
 * "Continuar com o Google": OAuth2 authorization code com PKCE. O `state` (contra CSRF) e o
 * `code_verifier` ficam no sessionStorage durante a ida ao Google; na volta, o código e o verifier
 * vão para o back, que troca pelo id_token com o segredo do cliente e devolve a nossa sessão.
 */
@Injectable({ providedIn: 'root' })
export class GoogleSignIn {
  private readonly api = inject(SocialApi);
  private readonly auth = inject(AuthStore);
  private readonly document = inject(DOCUMENT);

  /** null enquanto carrega ou quando está desligado no back (o botão não aparece). */
  readonly config = signal<GoogleConfig | null>(null);
  private loading = false;

  /** Pergunta ao back uma vez se o login com o Google está ligado. */
  load(): void {
    if (this.loading || this.config()) return;
    this.loading = true;
    this.api.googleConfig().subscribe({
      next: (c) => this.config.set(c.enabled && c.clientId ? c : null),
      error: () => (this.loading = false),
    });
  }

  /** Vai para o Google; `volta` é para onde ir depois de entrar. */
  async start(volta?: string): Promise<void> {
    const clientId = this.config()?.clientId;
    if (!clientId) return;
    const pending: Pending = { state: randomString(), verifier: randomString(), volta };
    sessionStorage.setItem(PENDING_KEY, JSON.stringify(pending));
    const params = new URLSearchParams({
      client_id: clientId,
      redirect_uri: this.redirectUri(),
      response_type: 'code',
      scope: 'openid email profile',
      state: pending.state,
      code_challenge: await challengeOf(pending.verifier),
      code_challenge_method: 'S256',
      prompt: 'select_account',
    });
    this.document.location.assign(`${AUTHORIZE_URL}?${params}`);
  }

  /**
   * Volta do Google: confere o `state` e troca o código pela sessão. O pendente é apagado antes,
   * então o mesmo código nunca é usado duas vezes. Devolve também o `volta` guardado na ida.
   */
  finish(code: string, state: string): { volta?: string; login: Observable<LoginResponse> } {
    const pending = readPending();
    sessionStorage.removeItem(PENDING_KEY);
    if (!pending || pending.state !== state) return { login: throwError(() => new Error('state')) };
    return {
      volta: pending.volta,
      login: this.auth.loginWithGoogle({
        code,
        redirectUri: this.redirectUri(),
        codeVerifier: pending.verifier,
      }),
    };
  }

  private redirectUri(): string {
    return `${this.document.location.origin}${GOOGLE_CALLBACK_PATH}`;
  }
}

function readPending(): Pending | null {
  try {
    const raw = sessionStorage.getItem(PENDING_KEY);
    return raw ? (JSON.parse(raw) as Pending) : null;
  } catch {
    return null;
  }
}

/** 32 bytes aleatórios em base64url (43 caracteres, o mínimo do PKCE). */
function randomString(): string {
  const bytes = new Uint8Array(32);
  crypto.getRandomValues(bytes);
  return base64Url(bytes);
}

async function challengeOf(verifier: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier));
  return base64Url(new Uint8Array(digest));
}

function base64Url(bytes: Uint8Array): string {
  let binary = '';
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
