import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input, OnInit, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { GoogleSignIn } from '../../core/auth/google-sign-in';
import { AuthFrame } from '../../shared/ui/auth-frame';
import { Logo } from '../../shared/ui/logo';
import { problemDetail } from '../signup/signup-errors';
import { safeReturn } from './login-page';

/**
 * /entrar/google — o Google volta para cá com ?code=&state= (ou ?error=). Troca o código pela
 * sessão e segue: cadastro completo vai para ?volta=; conta nova vai para /cadastro, que pede para
 * confirmar o nome e o usuário e depois os títulos (o e-mail já vem confirmado pelo Google).
 */
@Component({
  selector: 'ww-google-callback-page',
  imports: [AuthFrame, Logo, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ww-auth-frame art="entrar">
      <section aria-labelledby="google">
        <ww-logo class="brand" [size]="30" [mark]="true" />
        @if (message(); as message) {
          <h1 id="google">Não deu para entrar com o Google</h1>
          <p class="error" role="alert">{{ message }}</p>
          <a class="back" routerLink="/entrar">Voltar para o login</a>
        } @else {
          <h1 id="google">Entrando com o Google…</h1>
          <p class="lead" role="status">Só um instante.</p>
        }
      </section>
    </ww-auth-frame>
  `,
  styles: `
    section {
      display: flex;
      flex-direction: column;
      gap: var(--ww-space-3);
      width: min(100%, 360px);
      margin: 0 auto;
      text-align: center;
    }
    .brand {
      align-self: center;
    }
    h1 {
      margin-top: var(--ww-space-6);
      font-size: 28px;
      font-weight: 800;
      letter-spacing: var(--ww-tracking-display);
      line-height: 1.1;
    }
    .lead {
      color: var(--text-2);
    }
    .error {
      color: var(--ww-pink-strong);
      font-weight: 600;
    }
    .back {
      display: inline-flex;
      align-self: center;
      align-items: center;
      min-height: var(--ww-touch);
      color: var(--link);
      font-weight: 600;
    }
  `,
})
export class GoogleCallbackPage implements OnInit {
  readonly code = input<string>();
  readonly state = input<string>();
  /** ?error=access_denied quando a pessoa cancela no Google */
  readonly error = input<string>();

  private readonly google = inject(GoogleSignIn);
  private readonly router = inject(Router);
  protected readonly message = signal<string | null>(null);

  ngOnInit(): void {
    const code = this.code();
    const state = this.state();
    if (this.error() || !code || !state) {
      this.message.set(
        this.error() === 'access_denied'
          ? 'Você cancelou no Google. Dá para tentar de novo ou entrar com usuário e senha.'
          : 'O Google não mandou o que precisávamos. Tente de novo.',
      );
      return;
    }
    const { volta, login } = this.google.finish(code, state);
    login.subscribe({
      next: ({ account }) => {
        const back = safeReturn(volta);
        if (account.complete) this.router.navigateByUrl(back, { replaceUrl: true });
        // conta nova: o cadastro abre na confirmação do nome e do usuário
        else
          this.router.navigate(['/cadastro'], {
            queryParams: back !== '/' ? { volta: back } : {},
            replaceUrl: true,
          });
      },
      error: (e: unknown) =>
        this.message.set(
          e instanceof HttpErrorResponse
            ? (problemDetail(e) ?? 'Não deu pra entrar agora. Tente de novo em instantes.')
            : 'Esse link de login expirou. Comece de novo pelo botão do Google.',
        ),
    });
  }
}
