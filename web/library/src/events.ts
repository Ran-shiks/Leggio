/** The event WebSocket of the library pages: reconnects with a pause, stops after `session.revoked` or `server.stopping`. */
export interface LeggioEvent {
  name: string;
  payload: unknown;
}

/** `server.stopping` with reason idle and time left is only a warning (T5): the page stays connected. */
export function isIdleWarning(payload: unknown): boolean {
  const p = payload as { reason?: string; inSeconds?: number } | null;
  return p?.reason === 'idle' && (p.inSeconds ?? 0) > 0;
}

type Listener = (event: LeggioEvent) => void;

const listeners = new Set<Listener>();
let socket: WebSocket | null = null;
let stopped = false;
let delay = 1000;

export function onEvent(listener: Listener): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function connectEvents(): void {
  if (socket || stopped) return;
  const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
  const ws = new WebSocket(`${scheme}://${location.host}/api/v1/events`);
  socket = ws;
  ws.onopen = () => (delay = 1000);
  ws.onmessage = (message) => {
    let frame: { type?: string; name?: string; payload?: unknown };
    try {
      frame = JSON.parse(String(message.data));
    } catch {
      return;
    }
    if (frame.type !== 'event' || !frame.name) return;
    const idle = frame.name === 'server.stopping' && isIdleWarning(frame.payload);
    if (frame.name === 'session.revoked' || (frame.name === 'server.stopping' && !idle)) stopped = true;
    const event = { name: frame.name, payload: frame.payload };
    listeners.forEach((l) => l(event));
  };
  const beat = setInterval(() => {
    if (ws.readyState === WebSocket.OPEN)
      ws.send(JSON.stringify({ type: 'heartbeat', clientTime: Date.now() }));
  }, 30000);
  ws.onclose = () => {
    clearInterval(beat);
    socket = null;
    if (stopped) return;
    setTimeout(connectEvents, delay);
    delay = Math.min(delay * 2, 15000);
  };
}

/** Lets a page announce an event it knows about before the socket does (the page that pressed Stop). */
export function emitLocal(event: LeggioEvent): void {
  listeners.forEach((l) => l(event));
}
