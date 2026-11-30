// 'preview' só existe em sessões antigas já persistidas no navegador; o login novo sempre gera 'api'.
export type AuthMode = 'api' | 'preview';

export type UserRole = 'ADMIN' | 'ASSOCIATE';

export interface AuthUser {
  id: string;
  name: string;
  email: string;
  role?: UserRole;
  associateId?: string;
}

export interface LoginCredentials {
  email: string;
  password: string;
  rememberMe: boolean;
}

// Resposta de POST /api/v1/auth/login
export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface LoginResult {
  token: string;
  user: AuthUser;
  mode: AuthMode;
}
