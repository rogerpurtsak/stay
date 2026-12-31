import { config } from '../config';
import { tokenStorage } from '../auth/tokenStorage';
import { ApiError } from './errors';

export { ApiError };

export type ApiResponse<T> = { data: T; headers: Headers };

const DEFAULT_TIMEOUT_MS = 15_000;
// Stay search may legitimately take a while (provider call up to ~20 s on the server)
const SEARCH_TIMEOUT_MS = 45_000;

function timeoutFor(path: string): number {
  return path.includes('/stays') ? SEARCH_TIMEOUT_MS : DEFAULT_TIMEOUT_MS;
}

async function requestWithMeta<T>(path: string, options: RequestInit = {}): Promise<ApiResponse<T>> {
  const token = await tokenStorage.load();

  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...(options.headers as Record<string, string>),
  };

  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  // Never wait forever: an unreachable server must surface as an error, not an endless spinner.
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutFor(path));
  let response: Response;
  try {
    response = await fetch(`${config.apiUrl}${path}`, { ...options, headers, signal: controller.signal });
  } catch (e) {
    if ((e as { name?: string })?.name === 'AbortError') {
      throw new ApiError('The server took too long to respond. Check your connection and try again.', 0, 'TIMEOUT');
    }
    throw new ApiError('Could not reach the server. Check your connection.', 0, 'NETWORK');
  } finally {
    clearTimeout(timer);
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
  patch: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PATCH', body: body === undefined ? undefined : JSON.stringify(body) }),
  put: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PUT', body: body === undefined ? undefined : JSON.stringify(body) }),
  delete: <T = void>(path: string) => request<T>(path, { method: 'DELETE' }),
};
