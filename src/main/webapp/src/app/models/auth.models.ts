export interface LoginRequest {
  username: string;
  password: string;
}

export interface LoginResponse {
  token: string;
  tokenType: string;
  username: string;
  role: string;
  expiresAt: string;
}

export interface AuthSession {
  token: string;
  username: string;
  role: string;
  expiresAt: string;
}
