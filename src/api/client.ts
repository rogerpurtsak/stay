import { config } from '../config';
import { tokenStorage } from '../auth/tokenStorage';
import { ApiError } from './errors';

export { ApiError };

export type ApiResponse<T> = { data: T; headers: Headers };

async function requestWithMeta<T>(path: string, options: RequestInit = {}): Promise<ApiResponse<T>> {
  const token = await tokenStorage.load();

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(options.headers as Record<string, string>),
  };

  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  let response: Response;
  try {
    response = await fetch(`${config.apiUrl}${path}`, { ...options, headers });
  } catch {
    throw new ApiError('Could not reach the server. Check your connection.', 0, 'NETWORK');
  }

  if (!response.ok) {
    const error = await response.json().catch(() => ({ message: 'Request failed' }));
    throw new ApiError(error.message ?? 'Request failed', response.status, error.code ?? undefined);
  }

  // 201/204 responses from the API have no body
  const text = await response.text();
  const data = (text ? JSON.parse(text) : undefined) as T;
  return { data, headers: response.headers };
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  return (await requestWithMeta<T>(path, options)).data;
}

export const apiClient = {
  get: <T>(path: string) => request<T>(path),
  getWithMeta: <T>(path: string) => requestWithMeta<T>(path),
  post: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }),
  postWithMeta: <T>(path: string, body?: unknown) =>
    requestWithMeta<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) }),
  delete: <T = void>(path: string) => request<T>(path, { method: 'DELETE' }),
};
