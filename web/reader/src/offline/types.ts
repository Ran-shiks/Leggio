import type { Annotation, Locator } from '../host/Host';

/** `POST /sync` shapes (android/server `Dto.kt`: SyncOpDto, SyncRequestDto, SyncResponseDto). */
export type SyncOpType = 'annotation.upsert' | 'annotation.delete' | 'state.put';

export interface AnnotationDeletePayload {
  id: string;
  bookId: string;
}

export interface StatePayload {
  bookId: string;
  locator: Locator;
  progression: number;
  status?: 'to_read' | 'reading' | 'finished';
}

/** A change waiting in the browser. Stored in IndexedDB `leggio-offline`, object store `ops`, keyPath `opId`. */
export interface QueuedOp {
  /** Random UUID made when the user acted; the server applies each `opId` once. */
  opId: string;
  type: SyncOpType;
  payload: Annotation | AnnotationDeletePayload | StatePayload;
  /** `Date.now()` of the browser when the user acted. */
  clientUpdatedAt: number;
}

export type SyncStatus = 'applied' | 'duplicate' | 'superseded' | 'rejected';

export interface SyncResult {
  opId: string;
  status: SyncStatus;
  effectiveAt: number;
  error: string | null;
}

export interface SyncResponse {
  results: SyncResult[];
  serverTime: number;
  clockOffsetMs: number;
}

/** What the page shows: `data-state` of `sync-status`. */
export type SyncState = 'online' | 'offline' | 'syncing' | 'synced' | 'error';
