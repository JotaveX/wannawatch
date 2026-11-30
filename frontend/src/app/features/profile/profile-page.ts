import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Profile, ProfileActivity } from '../../core/api/models';
import { SocialApi } from '../../core/api/social-api';
import { AuthStore } from '../../core/auth/auth-store';
import { userColors } from '../../core/social/user-colors';
import { titleLink } from '../../core/title-link';
import { Avatar } from '../../shared/ui/avatar';
import { Button } from '../../shared/ui/button';
import { Icon } from '../../shared/ui/icon';
import { buMascot } from '../../shared/ui/mascots';
import { Poster } from '../../shared/ui/poster';
import { profileOwner } from './profile-resolver';

/**
 * Página de perfil (só leitura): quem é a pessoa no wannawatch?, os números, curtidas por semana
 * e os últimos curtidos. Em /perfil é o meu ("Editar perfil" leva aos Ajustes); em
 * /perfil/:username, o de outra pessoa (sem editar). A mesma instância serve de um perfil para o
 * outro: o router só troca o `data` resolvido.
 */
@Component({
  selector: 'ww-profile-page',
  imports: [RouterLink, Avatar, Button, Icon, Poster],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './profile-page.html',
  styleUrl: './profile-page.css',
})
export class ProfilePage {
  private readonly api = inject(SocialApi);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthStore);

  protected readonly titleLink = titleLink;
  /** Bu do estado vazio dos curtidos */
  protected readonly emptyBu = buMascot(7);
  /** no celular o avatar encolhe para o nome caber ao lado */
  protected readonly avatarSize = globalThis.matchMedia?.('(max-width: 479px)').matches ? 88 : 120;

  protected readonly profile = signal<Profile | null>(null);
  protected readonly loadError = signal(false);
  /** o arroba não existe (404) */
  protected readonly notFound = signal(false);
  /** arroba de outra pessoa; null = o meu perfil */
  protected readonly owner = signal<string | null>(null);
  protected readonly isMe = computed(() => this.owner() === null);
  protected readonly activity = signal<ProfileActivity | null>(null);
  protected readonly activityError = signal(false);

  protected readonly since = computed(() => {
    const p = this.profile();
    return p ? shortDate(p.memberSince) : null;
  });

  /** Cor da pessoa: pinta as semanas com curtidas. */
  protected readonly accent = computed(() => {
    const p = this.profile();
    return p ? userColors(p.user).bg : null;
  });

  /** 12 semanas; enquanto carrega, 12 vazias. `level` vai de 0 (nada) a 4 (a semana mais cheia). */
  protected readonly weeks = computed(() => {
    const counts = this.activity()?.weeklyLikes ?? Array<number>(12).fill(0);
    const max = Math.max(1, ...counts);
    return counts.map((count, i) => ({
      count,
      level: count === 0 ? 0 : Math.max(1, Math.ceil((count / max) * 4)),
      label: weekLabel(counts.length - 1 - i, count),
    }));
  });
  protected readonly likesInWeeks = computed(() =>
    this.weeks().reduce((sum, w) => sum + w.count, 0),
  );

  constructor() {
    // emite de novo quando se vai de um perfil para outro (/perfil/bia → /perfil/caio)
    this.route.data.pipe(takeUntilDestroyed()).subscribe((data) => {
      this.owner.set(profileOwner(this.route.snapshot, this.auth.user()?.username));
      this.profile.set((data['savedProfile'] as Profile | null | undefined) ?? null);
      this.activity.set(null);
      this.notFound.set(false);
      if (!this.profile()) this.load();
      this.loadActivity();
    });
  }

  protected load(): void {
    this.loadError.set(false);
    const owner = this.owner();
    (owner ? this.api.userProfile(owner) : this.api.profile())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (p) => this.profile.set(p),
        error: (e: unknown) => {
          if (e instanceof HttpErrorResponse && e.status === 404) this.notFound.set(true);
          else this.loadError.set(true);
        },
      });
  }

  protected loadActivity(): void {
    this.activityError.set(false);
    const owner = this.owner();
    (owner ? this.api.userActivity(owner) : this.api.profileActivity())
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({ next: (a) => this.activity.set(a), error: () => this.activityError.set(true) });
  }
}

/** "2026-11-25T…" → "25 de nov" (com o ano, se não for este). */
function shortDate(iso: string): string | null {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return null;
  const sameYear = date.getFullYear() === new Date().getFullYear();
  return date
    .toLocaleDateString('pt-BR', {
      day: 'numeric',
      month: 'short',
      ...(sameYear ? {} : { year: 'numeric' }),
    })
    .replace(/\./g, '');
}

function weekLabel(ago: number, count: number): string {
  const when = ago === 0 ? 'Esta semana' : ago === 1 ? 'Semana passada' : `${ago} semanas atrás`;
  const what = count === 0 ? 'nenhuma curtida' : count === 1 ? '1 curtida' : `${count} curtidas`;
  return `${when}: ${what}`;
}
