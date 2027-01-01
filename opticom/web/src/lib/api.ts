export type Me = {
  id: string; username: string; fullName?: string; role: 'ADMIN' | 'RESIDENT';
  buildingId: string; buildingName: string; block?: string; apartmentNumber?: string;
};
export type Door = { deviceId: string; name?: string; online: boolean; stuck: boolean; lastSeen?: string };
export type Call = { id: string; deviceId: string; status: string; startedAt: string };
export type Announcement = { id: string; title: string; body?: string; pinned: boolean; createdAt: string };
export type Ring = { id: string; deviceId: string; deviceName?: string };
export type Alarm = { id: string; location?: string; createdAt: string; username: string; apartmentNumber?: string };
export type Live = { ringing: Ring[]; alarms: Alarm[] };
export type Contact = { id: string; role: string; displayName?: string; phoneNumber?: string };
export type Person = {
  id: string; username: string; fullName?: string; role: string; apartmentNumber?: string; disabled: boolean;
};
export type LogEntry = {
  id: string; deviceName: string; username?: string; apartmentNumber?: string; time: string; result: string;
};

type Session = { accessToken: string; refreshToken: string };

/** status is missing when the server could not be reached. */
export class ApiError extends Error {
  status?: number;
  constructor(message: string, status?: number) {
    super(message);
    this.status = status;
  }
}

const KEY = 'opticom';
let session: Session | null = read();
let onEnd = () => {};

function read(): Session | null {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? 'null');
  } catch {
    return null;
  }
}

function keep(value: Session | null) {
  session = value;
  try {
    if (value) localStorage.setItem(KEY, JSON.stringify(value));
    else localStorage.removeItem(KEY);
  } catch {
    // A private window: the session ends with the page.
  }
}

export const hasSession = () => session !== null;
export const whenSessionEnds = (action: () => void) => { onEnd = action; };

async function send(method: string, path: string, body?: unknown, token?: string) {
  const headers: Record<string, string> = {};
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  let response: Response;
  let text: string;
  try {
    // Without a limit one request that hangs would stop the page from seeing any ring.
    response = await fetch(path, {
      method, headers, body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(8000),
    });
    text = await response.text();
  } catch {
    throw new ApiError('Cannot reach the server');
  }
  let data: unknown = {};
  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    // Not JSON, for example the error page of a web server in front.
  }
  return { ok: response.ok, status: response.status, data };
}

let renewing: Promise<void> | null = null;

/** Several requests can find the session too old at once. It is renewed only once. */
function renew(old: Session) {
  renewing ??= (async () => {
    const answer = await send('POST', '/api/auth/refresh', { refreshToken: old.refreshToken });
    if (answer.status === 401) {
      signOut();
      throw new ApiError('Your session has ended, please sign in again', 401);
    }
    // Any other problem is a problem of the server and not of the session.
    if (!answer.ok) throw new ApiError('The server has a problem, trying again', answer.status);
    keep(answer.data as Session);
  })().finally(() => { renewing = null; });
  return renewing;
}

export async function api<T = unknown>(method: string, path: string, body?: unknown): Promise<T> {
  const used = session;
  let answer = await send(method, path, body, used?.accessToken);
  if (answer.status === 401 && used) {
    if (session === used) await renew(used);
    answer = await send(method, path, body, session?.accessToken);
  }
  if (!answer.ok) {
    const { error } = answer.data as { error?: string };
    throw new ApiError(error || `Error ${answer.status}`, answer.status);
  }
  return answer.data as T;
}

export async function signIn(username: string, password: string) {
  const answer = await send('POST', '/api/auth/login', { username, password });
  if (answer.status === 401) throw new ApiError('Wrong username or password', 401);
  if (!answer.ok) {
    const { error } = answer.data as { error?: string };
    throw new ApiError(error || 'Could not sign in', answer.status);
  }
  keep(answer.data as Session);
}

export async function changePassword(oldPassword: string, newPassword: string) {
  await api('GET', '/api/users/me'); // renews the session now if it is too old
  // The server ends the old session before this answer arrives. Other requests that fail
  // meanwhile wait for the new session, as they do for a renewed one.
  renewing = (async () => {
    const answer = await send('POST', '/api/users/me/password', { oldPassword, newPassword }, session?.accessToken);
    if (!answer.ok) {
      const { error } = answer.data as { error?: string };
      throw new ApiError(error || `Error ${answer.status}`, answer.status);
    }
    keep(answer.data as Session);
  })().finally(() => { renewing = null; });
  return renewing;
}

export function signOut() {
  keep(null);
  onEnd();
}

/** Returns when the panel confirmed that the door is open, and throws in every other case. */
export async function openDoor(deviceId: string) {
  const path = `/api/devices/${encodeURIComponent(deviceId)}/open-door`;
  const { logId } = await api<{ logId: string }>('POST', path, {});
  for (let i = 0; i < 20; i++) {
    const { status } = await api<{ status: string }>('GET', `${path}/${logId}`);
    if (status === 'OPENED') return;
    if (status === 'EXPIRED') throw new Error('The panel was too slow, the door was not opened. Try again');
    if (status !== 'SENT' && status !== 'OPENING') throw new Error('The panel could not open the door');
    await new Promise(done => setTimeout(done, 500));
  }
  throw new Error('The panel did not answer. Check whether the door is open');
}
