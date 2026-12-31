/**
 * WAN-hardened reconnecting WebSocket client synced to a LaGram 1-to-1 pair room.
 * - Measures real RTT every 4s for adaptive cross-country dead-reckoning
 * - Adaptive pong watchdog detects silent Wi-Fi <-> 4G/5G drops and reconnects immediately
 * - Listens to browser 'online' event for instant recovery
 */
const PING_INTERVAL_MS = 4000;
const PONG_TIMEOUT_MS = 7500;

export class GameNetClient {
  constructor(ctx, handlers) {
    this.ctx = ctx;
    this.handlers = handlers;
    this.ws = null;
    this.connected = false;
    this.disposed = false;
    this.retryMs = 800;
    this.retryTimer = null;
    this.pingTimer = null;
    this.rttMs = null;
    this.lastPongAt = 0;
    this.lastPingSentAt = 0;
    this.paused = false;
    this._onBrowserOnline = () => this.reconnectNow();
    window.addEventListener("online", this._onBrowserOnline);
  }

  _buildWsUrl() {
    const raw = String(this.ctx.serverUrl || "").trim();
    if (!raw) return "";
    try {
      const u = new URL(raw);
      if (this.ctx.pairId && !u.searchParams.has("pair")) {
        u.searchParams.set("pair", this.ctx.pairId);
      }
      return u.toString();
    } catch {
      return raw;
    }
  }

  connect() {
    if (this.paused || this.disposed || !this.ctx.serverUrl || this.ws) return;
    this._clearTimers();
    try {
      const ws = new WebSocket(this._buildWsUrl());
      this.ws = ws;
      this._watchJoin(ws);

      ws.addEventListener("open", () => {
        if (this.ws !== ws) return;

        this.lastPongAt = performance.now();
        this.send({
          type: "hello",
          pairId: this.ctx.pairId,
          userId: this.ctx.myUserId,
          name: this.ctx.myName,
          requestedLevel: this.ctx.requestedLevel,
        });

        this._startPingLoop(ws);
      });

      ws.addEventListener("message", (ev) => {
        if (this.ws !== ws) return;
        const now = performance.now();
        if (typeof ev.data !== "string") return;
        // Any reply from this socket proves the resumed connection is alive.
        if (this.resumeCheckTimer != null) {
          clearTimeout(this.resumeCheckTimer);
          this.resumeCheckTimer = null;
        }
        this.lastPongAt = now;
        if (ev.data === "pong") {
          if (this.lastPingSentAt > 0) {
            const sample = Math.max(1, Math.round(now - this.lastPingSentAt));
            this.rttMs = this.rttMs === null ? sample : Math.round(this.rttMs * 0.6 + sample * 0.4);
            this.handlers.onPing?.(this.rttMs);
          }
          return;
        }
        let msg;
        try {
          msg = JSON.parse(ev.data);
        } catch {
          return;
        }
        if (!msg || typeof msg.type !== "string") return;
        if (msg.type === "pong") {
          const sent = Number(msg.t);
          if (Number.isFinite(sent) && sent > 0) {
            const sample = Math.max(1, Math.round(performance.now() - sent));
            this.rttMs = this.rttMs === null ? sample : Math.round(this.rttMs * 0.6 + sample * 0.4);
            this.handlers.onPing?.(this.rttMs);
          }
          return;
        }
        if (msg.type === "welcome") {
          clearTimeout(this.joinTimer);
          this.joinTimer = null;
          this.connected = true;
          this.retryMs = 800;
          this.handlers.onConnectionChange?.(true);
        }
        this.handlers.onMessage?.(msg);
      });

      ws.addEventListener("close", (event) => {
        if (this.ws !== ws) return;
        // An older tab must not reconnect and evict the newer session in a loop.
        if (event.code === 1000 && event.reason === "Replaced by new session") {
          this._handleDrop(ws);
          this.dispose();
          this.handlers.onReplaced?.();
          return;
        }
        this._handleDrop(ws);
      });
      ws.addEventListener("error", () => this._handleDrop(ws));
    } catch {
      this._handleDrop(null);
    }
  }

  // A transport can stay CONNECTING indefinitely or answer pings without joining a room.
  _watchJoin(ws) {
    clearTimeout(this.joinTimer);
    this.joinTimer = setTimeout(() => {
      if (this.ws !== ws || this.connected || this.paused || this.disposed) return;
      this._handleDrop(ws);
      try { ws.close(4000, "Room join timeout"); } catch {}
    }, 8000);
  }

  _handleDrop(originWs) {
    if (this.disposed || (originWs && originWs !== this.ws)) return;
    clearTimeout(this.joinTimer);
    this.joinTimer = null;

    this.ws = null;
    clearTimeout(this.resumeCheckTimer);
    this.resumeCheckTimer = null;
    if (originWs && originWs.readyState < 2) {
      try { originWs.close(4000, "Connection lost"); } catch {}
    }
    const was = this.connected;
    this.connected = false;
    this.rttMs = null;
    this.handlers.onPing?.(null);
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
    if (was) {
      this.handlers.onConnectionChange?.(false);
    }
    if (!this.disposed && !this.paused && !this.retryTimer) {
      const wait = Math.round(this.retryMs * (.75 + Math.random() * .25));
      this.retryMs = Math.min(6000, Math.round(this.retryMs * 1.5));
      this.retryTimer = setTimeout(() => {
        this.retryTimer = null;
        this.connect();
      }, wait);
    }
  }

  _sendPing(ws) {
    if (ws && ws.readyState === WebSocket.OPEN) {
      this.lastPingSentAt = performance.now();
      try { ws.send("ping"); } catch { this._handleDrop(ws); }
    }
  }

  _startPingLoop(ws) {
    if (this.paused || this.disposed || !ws || this.ws !== ws || ws.readyState !== WebSocket.OPEN) return;
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
    this.lastPongAt = performance.now();
    this._sendPing(ws);
    if (this.ws !== ws) return;
    this.pingTimer = setInterval(() => {
      if (this.paused || this.ws !== ws) return;
      if (ws.readyState !== WebSocket.OPEN) return this._handleDrop(ws);
      if (performance.now() - this.lastPongAt > PONG_TIMEOUT_MS) {
        try {
          ws.close(4000, "Pong timeout");
        } catch {
          // ignore
        }
        this._handleDrop(ws);
        return;
      }
      this._sendPing(ws);
    }, PING_INTERVAL_MS);
  }

  pause() {
    this.paused = true;
    this._clearTimers();
  }

  resume() {
    if (this.disposed) return;
    clearTimeout(this.resumeCheckTimer);
    this.resumeCheckTimer = null;
    this.paused = false;
    if (this.ws && !this.connected) this._watchJoin(this.ws);
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      const ws = this.ws;
      this._startPingLoop(ws);
      if (this.ws !== ws) return;
      this.resumeCheckTimer = setTimeout(() => {
        this.resumeCheckTimer = null;
        if (!this.paused && !this.disposed && this.ws === ws && ws.readyState === WebSocket.OPEN) {
          try {
            ws.close(4000, "Resume pong timeout");
          } catch {
            // ignore
          }
          this._handleDrop(ws);
        }
      }, 3100);
    } else {
      this.reconnectNow();
    }
  }

  reconnectNow() {
    if (this.paused || this.disposed || !this.ctx.serverUrl) return;
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) {
      if (this.ws.readyState === WebSocket.OPEN) {
        if (this.resumeCheckTimer == null) this.resume();
      }
      return;
    }
    if (this.ws) this._handleDrop(this.ws);
    this.retryMs = 600;
    if (this.retryTimer) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
    this.connect();
  }

  send(payload) {
    if (!this.disposed && this.ws && this.ws.readyState === WebSocket.OPEN) {
      const ws = this.ws;
      try {
        ws.send(JSON.stringify(payload));
        return true;
      } catch {
        this._handleDrop(ws);
      }
    }
    return false;
  }

  _clearTimers() {
    clearTimeout(this.joinTimer);
    this.joinTimer = null;
    if (this.retryTimer) {
      clearTimeout(this.retryTimer);
      this.retryTimer = null;
    }
    if (this.pingTimer) {
      clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
    if (this.resumeCheckTimer) {
      clearTimeout(this.resumeCheckTimer);
      this.resumeCheckTimer = null;
    }
  }

  dispose() {
    this.disposed = true;
    this.connected = false;
    window.removeEventListener("online", this._onBrowserOnline);
    this._clearTimers();
    if (this.ws) {
      try {
        this.ws.close(1000);
      } catch {
        // ignore
      }
      this.ws = null;
    }
  }
}
