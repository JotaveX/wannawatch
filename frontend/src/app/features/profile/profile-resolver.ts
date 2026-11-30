import { inject } from '@angular/core';
import { ActivatedRouteSnapshot, ResolveFn } from '@angular/router';
import { catchError, of } from 'rxjs';
import { Profile } from '../../core/api/models';
import { SocialApi } from '../../core/api/social-api';
import { AuthStore } from '../../core/auth/auth-store';

/**
 * De quem é o perfil da rota: o arroba de outra pessoa (/perfil/:username) ou null quando é o
 * meu (/perfil, /ajustes, ou /perfil com o meu próprio arroba).
 */
export function profileOwner(route: ActivatedRouteSnapshot, me: string | undefined): string | null {
  const username = route.paramMap.get('username')?.trim().toLowerCase();
  return username && username !== me?.toLowerCase() ? username : null;
}

/**
 * Traz o perfil antes de abrir a página. O router só começa a View Transition depois dos
 * resolvers: assim a foto da página nova já sai no tamanho final, em vez de "Carregando…"
 * que cresce no meio da animação (e era espremido até caber no tamanho capturado).
 * Se falhar, devolve null e a página tenta de novo sozinha (com o botão de "Tentar de novo").
 */
export const profileResolver: ResolveFn<Profile | null> = (route) => {
  const api = inject(SocialApi);
  const owner = profileOwner(route, inject(AuthStore).user()?.username);
  return (owner ? api.userProfile(owner) : api.profile()).pipe(catchError(() => of(null)));
};
