import { bffWsOrigin } from "@/lib/env";

/** Frames carry whole state, not diffs (docs/reference/sockets.md): add no diff logic here. */

export type Frame = { type: string; data: unknown };

type Listener = (frame: Frame) => void;

const RECONNECT_MIN_MS = 500;
const RECONNECT_MAX_MS = 10_000;

export class BffSocket {
  private socket: WebSocket | null = null;
  private readonly listeners = new Set<Listener>();
  private readonly subscriptions = new Map<string, { refs: number; payload: unknown }>();
  private retryMs = RECONNECT_MIN_MS;
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private closedByUs = false;
  private readonly reconnectListeners = new Set<() => void>();
  private hasOpened = false;

  constructor(private readonly path: string) {}

  connect(): void {
    if (this.socket && this.socket.readyState <= WebSocket.OPEN) {
      return;
    }
    this.closedByUs = false;
    const socket = new WebSocket(`${bffWsOrigin()}${this.path}`);
    this.socket = socket;

    socket.onopen = () => {
      this.retryMs = RECONNECT_MIN_MS;
      // On every open, not just reconnects: a subscribe sent while CONNECTING went nowhere.
      for (const { payload } of this.subscriptions.values()) {
        socket.send(JSON.stringify(payload));
      }
      if (this.hasOpened) for (const listener of this.reconnectListeners) listener();
      this.hasOpened = true;
    };

    socket.onmessage = (event) => {
      let frame: Frame;
      try {
        frame = JSON.parse(event.data as string) as Frame;
      } catch {
        return;
      }
      for (const listener of this.listeners) {
        listener(frame);
      }
    };

    socket.onclose = () => {
      this.socket = null;
      if (this.closedByUs) {
        return;
      }
      this.reconnectTimer = setTimeout(() => this.connect(), this.retryMs);
      this.retryMs = Math.min(this.retryMs * 2, RECONNECT_MAX_MS);
    };
  }

  close(): void {
    this.closedByUs = true;
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    this.socket?.close();
    this.socket = null;
  }

  /** After a reconnect, never the first open: frames in the gap are lost, so their state must be refetched. */
  onReconnect(listener: () => void): () => void {
    this.reconnectListeners.add(listener);
    return () => this.reconnectListeners.delete(listener);
  }

  onFrame(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  subscribe(key: string, subscribePayload: unknown, unsubscribePayload: unknown): () => void {
    const existing = this.subscriptions.get(key);
    if (existing) {
      existing.refs += 1;
    } else {
      this.subscriptions.set(key, { refs: 1, payload: subscribePayload });
      this.send(subscribePayload);
    }

    let released = false;
    return () => {
      if (released) {
        return;
      }
      released = true;
      const entry = this.subscriptions.get(key);
      if (!entry) {
        return;
      }
      entry.refs -= 1;
      if (entry.refs === 0) {
        this.subscriptions.delete(key);
        this.send(unsubscribePayload);
      }
    };
  }

  private send(payload: unknown): void {
    if (this.socket?.readyState === WebSocket.OPEN) {
      this.socket.send(JSON.stringify(payload));
    }
  }
}
