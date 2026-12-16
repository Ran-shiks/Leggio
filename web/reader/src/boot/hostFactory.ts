import { AndroidHost } from '../host/AndroidHost';
import { HttpHost } from '../host/HttpHost';
import type { Annotation, BookInfo, Host, ReaderSettings, ReadingState } from '../host/Host';
import { TestHost } from '../host/TestHost';
import { OfflineHost } from '../offline/OfflineHost';
import { OfflineQueue } from '../offline/queue';
import { SyncClient } from '../offline/SyncClient';

interface Seed {
  books?: BookInfo[];
  states?: ReadingState[];
  annotations?: Annotation[];
  colors?: Record<number, string>;
  settings?: ReaderSettings;
}

/** `host=test` -> TestHost fed from window.__leggioSeed; AndroidBridge -> AndroidHost; else HttpHost when served by the phone's server. */
export interface Hosts {
  host: Host;
  testHost: TestHost | null;
  /** PC browser only: the HttpHost under the offline wrapper, and the sync client. */
  http?: HttpHost;
  sync?: SyncClient;
}

export function createHost(params: URLSearchParams): Hosts | null {
  if (params.get('host') === 'test') {
    const testHost = new TestHost();
    const seed = (window as unknown as { __leggioSeed?: Seed }).__leggioSeed ?? {};
    seed.books?.forEach((b) => testHost.addBook(b));
    seed.states?.forEach((s) => testHost.setState(s));
    if (seed.annotations) testHost.seedAnnotations(seed.annotations);
    if (seed.colors) testHost.setColors(seed.colors);
    if (seed.settings) testHost.setSettings(seed.settings);
    return { host: testHost, testHost };
  }
  if (window.AndroidBridge) return { host: new AndroidHost(window.AndroidBridge), testHost: null };
  if (params.get('host') === 'http' || (!params.has('host') && location.pathname.startsWith('/reader/'))) {
    const http = new HttpHost();
    const sync = new SyncClient(new OfflineQueue());
    return { host: new OfflineHost(http, sync.queue, sync), testHost: null, http, sync };
  }
  return null;
}
