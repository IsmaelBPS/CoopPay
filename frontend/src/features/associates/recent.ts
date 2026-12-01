import type { AssociateResponse } from './types';

const RECENT_KEY = 'cooppay.recentAssociates';
export function loadRecentAssociates(): AssociateResponse[] {
  try {
    const raw = sessionStorage.getItem(RECENT_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as AssociateResponse[]) : [];
  } catch {
    return [];
  }
}

export function saveRecentAssociates(items: AssociateResponse[]): void {
  try {
    sessionStorage.setItem(RECENT_KEY, JSON.stringify(items.slice(0, 8)));
  } catch {
    // Ignore storage quota errors
  }
}
