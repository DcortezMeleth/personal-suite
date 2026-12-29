// The one way the suite's screens talk to their backend.
//
// Every backend answers under /api and, when something fails, with
// {"error": "…"} (libs/server's ApiError). This turns that into a thrown
// Error carrying the message, so a screen only ever handles one failure
// shape and shows the person the backend's own words.
const BASE = "/api";

/** A failed request: the backend's message, and the status it came with. */
export class ApiError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

async function failure(response: Response, what: string): Promise<ApiError> {
  let message = `${what} → ${response.status}`;
  try {
    const body = (await response.json()) as { error?: unknown } | null;
    if (typeof body?.error === "string" && body.error) message = body.error;
  } catch {
    // Not JSON (a proxy's error page, say): the status is the best we have.
  }
  return new ApiError(message, response.status);
}

// A 204, or any other empty body, reads as undefined rather than failing in
// JSON.parse, so callers expecting nothing back go through the same path.
async function read<T>(response: Response, what: string): Promise<T> {
  if (!response.ok) throw await failure(response, what);
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

/** A JSON request under /api: `request("POST", "/schools", { name })`. */
export async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const response = await fetch(`${BASE}${path}`, {
    method,
    headers: body === undefined ? undefined : { "Content-Type": "application/json" },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return read<T>(response, `${method} ${path}`);
}

/**
 * A multipart upload under /api. The FormData carries no Content-Type of its
 * own: the browser sets it, so that the boundary matches the body.
 */
export async function upload<T>(path: string, form: FormData): Promise<T> {
  const response = await fetch(`${BASE}${path}`, { method: "POST", body: form });
  return read<T>(response, `upload ${path}`);
}

/** Outside /api: `/health` sits at the root. */
export async function fetchJson<T>(url: string): Promise<T> {
  return read<T>(await fetch(url), `GET ${url}`);
}

export const api = {
  get: <T>(path: string) => request<T>("GET", path),
  post: <T>(path: string, body?: unknown) => request<T>("POST", path, body),
  put: <T>(path: string, body?: unknown) => request<T>("PUT", path, body),
  patch: <T>(path: string, body?: unknown) => request<T>("PATCH", path, body),
  del: <T = void>(path: string, body?: unknown) => request<T>("DELETE", path, body),
  upload,
};
