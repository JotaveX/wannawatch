import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { Icon } from '../../shared/ui/icon';

/**
 * Paginação simples (anterior · "Página X de Y" · próxima) das listas do /admin/videos.
 * Some quando tudo cabe numa página só.
 */
@Component({
  selector: 'ww-pager',
  imports: [Icon],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (pages() > 1) {
      <nav [attr.aria-label]="label()">
        <button
          type="button"
          aria-label="Página anterior"
          [disabled]="page() <= 1"
          (click)="page.set(page() - 1)"
        >
          <ww-icon name="chevron-left" [size]="20" />
        </button>
        <span aria-live="polite">Página {{ page() }} de {{ pages() }}</span>
        <button
          type="button"
          aria-label="Próxima página"
          [disabled]="page() >= pages()"
          (click)="page.set(page() + 1)"
        >
          <ww-icon name="chevron-right" [size]="20" />
        </button>
      </nav>
    }
  `,
  styles: `
    nav {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: var(--ww-space-3);
      margin-top: var(--ww-space-8);
    }
    span {
      min-width: 12ch;
      color: var(--text-2);
      font-size: 14px;
      font-variant-numeric: tabular-nums;
      text-align: center;
    }
    button {
      display: grid;
      place-items: center;
      width: var(--ww-touch);
      height: var(--ww-touch);
      padding: 0;
      border: var(--ww-hairline) solid var(--border);
      border-radius: 50%;
      background: var(--surface);
      color: var(--text);
      cursor: pointer;
    }
    button:disabled {
      opacity: 0.4;
      cursor: not-allowed;
    }
    button:focus-visible {
      outline: 3px solid var(--focus-ring);
      outline-offset: 2px;
    }
  `,
})
export class Pager {
  readonly page = model.required<number>();
  readonly pages = input.required<number>();
  readonly label = input('Paginação');
}
