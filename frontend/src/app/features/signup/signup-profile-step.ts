import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { AuthStore } from '../../core/auth/auth-store';
import { Button } from '../../shared/ui/button';
import { nameErrors } from './signup-account-step';
import { problemDetail } from './signup-errors';

type Field = 'displayName' | 'username';

/**
 * Conta criada pelo Google: o nome e o usuário vêm de lá já preenchidos. A pessoa confirma (ou
 * troca) os dois antes de seguir para os títulos.
 */
@Component({
  selector: 'ww-signup-profile-step',
  imports: [Button],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './signup-form.css',
  template: `
    <h1 #heading tabindex="-1">Como te chamam por aqui?</h1>
    <p class="lead">Trouxemos do Google. Pode manter ou trocar.</p>

    <form (submit)="submit($event)" novalidate>
      @for (f of fields; track f.name) {
        <label>
          <span>{{ f.label }}</span>
          @if (f.help) {
            <span class="help" [id]="'help-' + f.name">{{ f.help }}</span>
          }
          <input
            [name]="f.name"
            type="text"
            [attr.autocomplete]="f.autocomplete"
            [attr.autocapitalize]="f.name === 'displayName' ? 'words' : 'none'"
            spellcheck="false"
            required
            [attr.aria-invalid]="!!errors()[f.name]"
            [attr.aria-describedby]="describedBy(f.name, !!f.help)"
            [value]="values()[f.name]"
            (input)="set(f.name, $any($event.target).value)"
          />
          @if (errors()[f.name]; as error) {
            <span class="error" [id]="'erro-' + f.name">{{ error }}</span>
          }
        </label>
      }
      @if (alert(); as alert) {
        <p class="error alert" role="alert">{{ alert }}</p>
      }
      <button wwButton variant="primary" size="lg" type="submit" [disabled]="busy()">
        {{ busy() ? 'Salvando…' : 'Continuar' }}
      </button>
    </form>
  `,
})
export class SignupProfileStep {
  private readonly auth = inject(AuthStore);
  private readonly heading = viewChild.required<ElementRef<HTMLElement>>('heading');

  protected readonly fields: { name: Field; label: string; autocomplete: string; help?: string }[] =
    [
      { name: 'displayName', label: 'Como quer ser chamado', autocomplete: 'name' },
      {
        name: 'username',
        label: 'Usuário',
        autocomplete: 'username',
        help: 'É assim que seus amigos te acham. Letras minúsculas, números, _ ou ponto.',
      },
    ];

  protected readonly values = signal<Record<Field, string>>({
    displayName: this.auth.user()?.displayName ?? '',
    username: this.auth.user()?.username ?? '',
  });
  protected readonly errors = signal<Partial<Record<Field, string>>>({});
  protected readonly alert = signal<string | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    afterNextRender(() => this.heading().nativeElement.focus());
  }

  protected set(field: Field, value: string): void {
    this.values.update((v) => ({ ...v, [field]: value }));
    if (this.errors()[field]) this.errors.update(({ [field]: _, ...rest }) => rest);
  }

  protected describedBy(field: Field, help: boolean): string | null {
    const ids = [
      help ? `help-${field}` : null,
      this.errors()[field] ? `erro-${field}` : null,
    ].filter(Boolean);
    return ids.length ? ids.join(' ') : null;
  }

  protected submit(event: Event): void {
    event.preventDefault();
    if (this.busy()) return;
    const v = this.values();
    const errors = nameErrors(v);
    this.errors.set(errors);
    this.alert.set(null);
    if (Object.keys(errors).length) {
      this.alert.set('Confira os campos destacados.');
      return;
    }
    this.busy.set(true);
    this.auth.confirmProfile(v.displayName.trim(), v.username.trim().toLowerCase()).subscribe({
      // a página segue para os títulos sozinha (o AuthStore já tem a conta)
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.alert.set(problemDetail(e) ?? 'Não deu pra salvar agora. Tente de novo em instantes.');
      },
    });
  }
}
