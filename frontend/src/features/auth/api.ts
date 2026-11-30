import { apiRequest } from '../../shared/api/http';
import type { AuthUser, LoginCredentials, LoginResult, TokenResponse, UserRole } from './types';

function derivedDisplayNameFromEmail(email: string): string {
  const localPart = email.split('@')[0] ?? 'Associado';
  const words = localPart
    .split(/[._-]+/)
    .map((part) => part.trim())
    .filter(Boolean)
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1).toLowerCase());

  return words.length > 0 ? words.join(' ') : 'Associado CoopPay';
}

interface JwtClaims {
  sub?: string;
  role?: UserRole;
  associateId?: string;
}

// Só lê o payload para montar a UI (id, perfil). Quem valida a assinatura é a API.
function decodeJwtClaims(token: string): JwtClaims {
  try {
    const payload = token.split('.')[1] ?? '';
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const bytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
    return JSON.parse(new TextDecoder().decode(bytes)) as JwtClaims;
  } catch {
    return {};
  }
}

// O token não carrega o nome (muda com o tempo); busca no cadastro do próprio associado.
async function fetchAssociateName(associateId: string, token: string): Promise<string | null> {
  try {
    const associate = await apiRequest<{ name: string }>(`/associates/${encodeURIComponent(associateId)}`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    return associate.name || null;
  } catch {
    return null;
  }
}

export async function loginWithCredentials({
  email,
  password,
}: Pick<LoginCredentials, 'email' | 'password'>): Promise<LoginResult> {
  const response = await apiRequest<TokenResponse>('/auth/login', {
    method: 'POST',
    body: JSON.stringify({ email, password }),
  });

  const token = response.accessToken;
  const claims = decodeJwtClaims(token);
  const name =
    (claims.associateId && (await fetchAssociateName(claims.associateId, token))) ||
    derivedDisplayNameFromEmail(email);

  const user: AuthUser = {
    id: claims.sub ?? '',
    name,
    email,
    role: claims.role,
    associateId: claims.associateId,
  };

  return { token, user, mode: 'api' };
}
