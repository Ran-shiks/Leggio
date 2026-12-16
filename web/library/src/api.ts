/** JSON shapes of the server API (the design notes, "DTOs"). Field names are the contract. */

export interface BookDto {
  id: string;
  format: 'epub' | 'pdf';
  title: string;
  author: string;
  fileUrl: string;
  coverUrl: string | null;
  hasText: boolean | null;
  sizeBytes: number;
  source: 'import' | 'share' | 'upload';
  addedAt: number;
  shelfIds: string[];
  progression: number | null;
  status: 'to_read' | 'reading' | 'finished' | null;
  lastOpenedAt: number | null;
}

export interface ShelfDto {
  id: string;
  name: string;
  sortOrder: number;
  bookCount: number;
}

export interface DeviceDto {
  id: string;
  label: string;
  profileId: string;
  role: 'owner' | 'guest';
  status: 'pending' | 'approved' | 'revoked';
  createdAt: number;
  lastSeenAt: number | null;
  connected: boolean;
}

export interface ServerSettingsDto {
  port: number;
  idleTimeoutMin: number;
  maxClients: number;
  maxUploadMb: number;
  backupReminderDays: number;
}

export interface DeletionImpactDto {
  highlights: number;
  notes: number;
  perProfile: { profileId: string; highlights: number; notes: number }[];
}

export interface ApiErrorBody {
  error: { code: string; message: string };
  existingBookId?: string;
  existingTitle?: string;
}

export interface MeDto {
  profile: { id: string; name: string; role: 'owner' | 'guest' };
  role: 'owner' | 'guest';
  permissions: { canDownload: boolean; canUpload: boolean };
  device: DeviceDto;
}

/** T4: one guest in `GET /profiles` (see GuestDto in Dto.kt). */
export interface GuestDto {
  id: string;
  name: string;
  canDownload: boolean;
  canUpload: boolean;
  createdAt: number;
  lastAccessAt: number | null;
  shelfIds: string[];
  devices: DeviceDto[];
  highlights: number;
  notes: number;
}

/** T4: one line of `GET /books/{id}/overlays`. */
export interface OverlayGuestDto {
  profileId: string;
  name: string;
  shown: boolean;
}

/** T5: `POST /backup/restore` answer (RestoreResultDto). Errors: `not_a_backup`, `backup_too_new` (400). */
export interface RestoreResultDto {
  restored: boolean;
  restarting: boolean;
  bookCount: number;
}

/** Answer of `POST /auth/join`: 200 entered, 202 waiting. */
export type JoinAnswer =
  | { status: 'entered' }
  | {
      status: 'waiting_for_approval';
      requestId: string;
      deviceId: string;
      deviceSecret: string;
      message: string;
    };

export type RequestStatus = {
  status: 'pending' | 'approved' | 'rejected' | 'expired';
  message: string | null;
};

/** localStorage keys of an approved browser. */
export const STORAGE = { deviceId: 'leggio.deviceId', deviceSecret: 'leggio.deviceSecret' } as const;

/** An answer other than 2xx: status, the server's `error.code` and message, and the whole body. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly body: ApiErrorBody | null,
  ) {
    super(message);
  }
}

let unauthorizedHook: (() => void) | null = null;
/** Called when a request answers 401 (the session is gone). */
export function onUnauthorized(hook: () => void): void {
  unauthorizedHook = hook;
}

const BASE = '/api/v1';

interface RequestOptions {
  json?: unknown;
  body?: BodyInit;
  contentType?: string;
  quiet401?: boolean;
}

async function request(method: string, path: string, options: RequestOptions = {}): Promise<Response> {
  const headers: Record<string, string> = {};
  let body = options.body;
  if (options.json !== undefined) {
    headers['content-type'] = 'application/json';
    body = JSON.stringify(options.json);
  } else if (options.contentType) headers['content-type'] = options.contentType;
  const res = await fetch(`${BASE}${path}`, { method, headers, body, credentials: 'same-origin' });
  if (res.ok) return res;
  const parsed = await res.json().then(
    (value: ApiErrorBody) => value,
    () => null,
  );
  if (res.status === 401 && !options.quiet401) unauthorizedHook?.();
  throw new ApiError(
    res.status,
    parsed?.error?.code ?? 'error',
    parsed?.error?.message ?? res.statusText,
    parsed,
  );
}

async function json<T>(method: string, path: string, options?: RequestOptions): Promise<T> {
  const res = await request(method, path, options);
  return (await res.json()) as T;
}

/** Thin typed client over fetch (cookie session). */
export const api = {
  join(code: string, name: string | null): Promise<JoinAnswer> {
    const deviceId = localStorage.getItem(STORAGE.deviceId);
    const deviceSecret = localStorage.getItem(STORAGE.deviceSecret);
    const known = deviceId && deviceSecret ? { deviceId, deviceSecret } : {};
    return json<JoinAnswer>('POST', '/auth/join', {
      json: { code, ...(name ? { name } : {}), ...known },
      quiet401: true,
    });
  },
  pollRequest(requestId: string): Promise<RequestStatus> {
    return json<RequestStatus>('GET', `/auth/requests/${encodeURIComponent(requestId)}`, { quiet401: true });
  },
  /** Throws an ApiError 401 (without calling the unauthorized hook) when there is no session. */
  me(): Promise<MeDto> {
    return json<MeDto>('GET', '/me', { quiet401: true });
  },
  async logout(): Promise<void> {
    await request('POST', '/auth/logout');
  },
  listBooks(query: {
    q?: string;
    shelf?: string;
    status?: string;
    source?: string;
    sort?: string;
  }): Promise<BookDto[]> {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query)) if (value) params.set(key, value);
    const qs = params.toString();
    return json<BookDto[]>('GET', `/books${qs ? `?${qs}` : ''}`);
  },
  getBook(id: string): Promise<BookDto> {
    return json<BookDto>('GET', `/books/${encodeURIComponent(id)}`);
  },
  patchBook(id: string, patch: { title?: string; author?: string; shelfIds?: string[] }): Promise<BookDto> {
    return json<BookDto>('PATCH', `/books/${encodeURIComponent(id)}`, { json: patch });
  },
  async putCover(id: string, file: File): Promise<void> {
    await request('PUT', `/books/${encodeURIComponent(id)}/cover`, {
      body: file,
      contentType: file.type || 'image/jpeg',
    });
  },
  deletionImpact(id: string): Promise<DeletionImpactDto> {
    return json<DeletionImpactDto>('GET', `/books/${encodeURIComponent(id)}/deletion-impact`);
  },
  async deleteBook(id: string): Promise<void> {
    await request('DELETE', `/books/${encodeURIComponent(id)}`);
  },
  listShelves(): Promise<ShelfDto[]> {
    return json<ShelfDto[]>('GET', '/shelves');
  },
  createShelf(name: string): Promise<ShelfDto> {
    return json<ShelfDto>('POST', '/shelves', { json: { name } });
  },
  renameShelf(id: string, name: string): Promise<ShelfDto> {
    return json<ShelfDto>('PATCH', `/shelves/${encodeURIComponent(id)}`, { json: { name } });
  },
  async deleteShelf(id: string): Promise<void> {
    await request('DELETE', `/shelves/${encodeURIComponent(id)}`);
  },
  upload(file: File, shelfId: string | null): Promise<BookDto> {
    const form = new FormData();
    if (shelfId) form.append('shelfId', shelfId);
    form.append('file', file, file.name);
    return json<BookDto>('POST', '/books', { body: form });
  },
  async listDevices(): Promise<DeviceDto[]> {
    return (await json<{ devices: DeviceDto[] }>('GET', '/devices')).devices;
  },
  async revokeDevice(id: string): Promise<void> {
    await request('POST', `/devices/${encodeURIComponent(id)}/revoke`);
  },
  async listGuests(): Promise<GuestDto[]> {
    return (await json<{ profiles: GuestDto[] }>('GET', '/profiles')).profiles;
  },
  patchGuest(
    id: string,
    patch: { name?: string; canDownload?: boolean; canUpload?: boolean },
  ): Promise<GuestDto> {
    return json<GuestDto>('PATCH', `/profiles/${encodeURIComponent(id)}`, { json: patch });
  },
  async putGuestShelves(id: string, shelfIds: string[]): Promise<void> {
    await request('PUT', `/profiles/${encodeURIComponent(id)}/shelves`, { json: { shelfIds } });
  },
  async deleteGuest(id: string): Promise<void> {
    await request('DELETE', `/profiles/${encodeURIComponent(id)}`);
  },
  demoteDevice(deviceId: string, name: string): Promise<GuestDto> {
    return json<GuestDto>('POST', `/devices/${encodeURIComponent(deviceId)}/demote`, { json: { name } });
  },
  async listOverlays(bookId: string): Promise<OverlayGuestDto[]> {
    return (await json<{ guests: OverlayGuestDto[] }>('GET', `/books/${encodeURIComponent(bookId)}/overlays`))
      .guests;
  },
  async putOverlays(bookId: string, profileIds: string[]): Promise<void> {
    await request('PUT', `/books/${encodeURIComponent(bookId)}/overlays`, { json: { profileIds } });
  },
  getServerSettings(): Promise<ServerSettingsDto> {
    return json<ServerSettingsDto>('GET', '/settings/server');
  },
  putServerSettings(settings: ServerSettingsDto): Promise<ServerSettingsDto> {
    return json<ServerSettingsDto>('PUT', '/settings/server', { json: settings });
  },
  async stopServer(): Promise<void> {
    await request('POST', '/server/stop');
  },
};
