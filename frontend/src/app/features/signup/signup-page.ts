import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  input,
  untracked,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthStore, SignupStep } from '../../core/auth/auth-store';
import { AuthArt, AuthFrame } from '../../shared/ui/auth-frame';
import { Logo } from '../../shared/ui/logo';
import { safeReturn } from '../login/login-page';
import { SignupAccountStep } from './signup-account-step';
import { SignupEmailStep } from './signup-email-step';
import { SignupProfileStep } from './signup-profile-step';
import { SignupTitlesStep } from './signup-titles-step';

type Step = { key: Exclude<SignupStep, 'done'>; label: string; art: AuthArt };

const STEPS: Step[] = [
  { key: 'account', label: 'Sua conta', art: 'cadastro' },
  { key: 'titles', label: 'Do que você gosta', art: 'favoritos' },
  { key: 'email', label: 'Confirme o e-mail', art: 'email' },
];

/** Pelo Google o e-mail já vem confirmado: a conta vira "confirmar nome e usuário" e some o código. */
const GOOGLE_STEPS: Step[] = [
  { key: 'profile', label: 'Sua conta', art: 'cadastro' },
  { key: 'titles', label: 'Do que você gosta', art: 'favoritos' },
];

/**
 * Cadastro em 3 etapas: conta → pelo menos 5 títulos (e um favorito, opcional) → confirmar o
 * e-mail. Pelo Google são 2: confirmar o nome e o usuário → títulos (o e-mail já vem confirmado). A etapa vem do AuthStore (que vem do back), então recarregar a página ou entrar de novo
 * continua de onde parou. Terminou: vai para ?volta= ou para o início.
 */
@Component({
  selector: 'ww-signup-page',
  imports: [
    AuthFrame,
    Logo,
    RouterLink,
    SignupAccountStep,
    SignupProfileStep,
    SignupTitlesStep,
    SignupEmailStep,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './signup-page.html',
  styleUrl: './signup-page.css',
})
export class SignupPage {
  /** ?volta=/swipe — para onde ir no fim */
  readonly volta = input<string>();

  protected readonly auth = inject(AuthStore);
  private readonly router = inject(Router);

  protected readonly step = this.auth.signupStep;
  protected readonly steps = computed(() =>
    this.step() === 'profile' || (this.step() === 'titles' && this.auth.account()?.emailVerified)
      ? GOOGLE_STEPS
      : STEPS,
  );
  protected readonly index = computed(() => this.steps().findIndex((s) => s.key === this.step()));
  /** Cada etapa tem o seu Bu na moldura. */
  protected readonly art = computed(() => this.steps()[Math.max(this.index(), 0)].art);

  constructor() {
    effect(() => {
      if (this.step() === 'done')
        untracked(() => this.router.navigateByUrl(safeReturn(this.volta())));
    });
  }

  /** Sair no meio do cadastro: dá para continuar depois entrando de novo. */
  protected logout(): void {
    this.auth.logout();
    this.router.navigateByUrl('/');
  }
}
