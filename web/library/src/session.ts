import { api, type MeDto } from './api';

let current: MeDto | null = null;

/** Who this browser is (`GET /me`), read once after entering and again after `library.changed`. */
export async function loadMe(): Promise<MeDto> {
  current = await api.me();
  const app = document.getElementById('app');
  if (app) app.dataset.role = current.role;
  return current;
}

export function me(): MeDto | null {
  return current;
}

export const isGuest = (): boolean => current?.role === 'guest';
