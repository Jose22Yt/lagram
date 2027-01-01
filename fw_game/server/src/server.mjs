import http from "node:http";
import { ProgressStore } from "./db.mjs";
import { MAX_LEVELS, RoomManager, parsePairId } from "./rooms.mjs";
import { acceptWebSocket } from "./ws.mjs";

const KEEPALIVE_INTERVAL_MS = 25_000;
const STALE_SOCKET_MS = 55_000;

export function createFwServer({ port = Number(process.env.PORT || 8787), dbPath } = {}) {
  const store = new ProgressStore(dbPath);
  const rooms = new RoomManager(store);
  const sockets = new Set();
  const startedAt = Date.now();

  const server = http.createServer((req, res) => {
    let url;
    try {
      url = new URL(req.url || "/", "http://localhost");
    } catch {
      res.writeHead(400, { "Content-Type": "application/json; charset=utf-8" });
      res.end(JSON.stringify({ ok: false, error: "bad_url" }));
      return;
    }
    res.setHeader("Access-Control-Allow-Origin", "*");
    res.setHeader("Content-Type", "application/json; charset=utf-8");

    if (req.method === "GET" && url.pathname === "/health") {
      res.writeHead(200);
      res.end(
        JSON.stringify({
          ok: true,
          service: "lagram-fw-server",
          protocol: 3,
          levels: MAX_LEVELS,
          rooms: rooms.getRoomCount(),
          connections: rooms.getConnectionCount(),
          uptimeSec: Math.floor((Date.now() - startedAt) / 1000),
        })
      );
      return;
    }

    if (req.method === "GET" && url.pathname.startsWith("/api/progress/")) {
      let rawId;
      try {
        rawId = decodeURIComponent(url.pathname.slice("/api/progress/".length));
      } catch {
        res.writeHead(400);
        res.end(JSON.stringify({ ok: false, error: "pair_id inválido" }));
        return;
      }
      const parsed = parsePairId(rawId);
      if (!parsed) {
        res.writeHead(400);
        res.end(JSON.stringify({ ok: false, error: "pair_id inválido" }));
        return;
      }
      const progress = store.getProgress(parsed.pairId) || {
        pairId: parsed.pairId,
        unlockedLevel: 1,
        lastLevel: 1,
        completedCount: 0,
        totalLevels: MAX_LEVELS,
        roles: { [parsed.userA]: "fire", [parsed.userB]: "water" },
        levels: {},
      };
      res.writeHead(200);
      res.end(JSON.stringify({ ok: true, progress }));
      return;
    }

    res.writeHead(404);
    res.end(JSON.stringify({ ok: false, error: "not_found" }));
  });

  server.on("upgrade", (req, socket) => {
    let url;
    try {
      url = new URL(req.url || "/", "http://localhost");
    } catch {
      socket.write("HTTP/1.1 400 Bad Request\r\n\r\n");
      socket.destroy();
      return;
    }
    if (url.pathname !== "/ws" && url.pathname !== "/") {
      socket.write("HTTP/1.1 404 Not Found\r\n\r\n");
      socket.destroy();
      return;
    }

    let handler = null;
    let ws = null;
    ws = acceptWebSocket(
      req,
      socket,
      (msg) => handler?.handleMessage(msg),
      () => {
        if (ws) sockets.delete(ws);
        handler?.detach();
      }
    );
    if (ws) {
      sockets.add(ws);
      handler = rooms.attachClient(ws);
    }
  });

  // Server-side keepalive sweep prevents cloud proxies from dropping idle sockets
  // and promptly removes half-open connections across mobile networks / countries.
  const keepaliveTimer = setInterval(() => {
    const now = Date.now();
    for (const ws of Array.from(sockets)) {
      if (!ws.isOpen()) {
        sockets.delete(ws);
        continue;
      }
      if (now - ws.getLastSeenAt() > STALE_SOCKET_MS) {
        sockets.delete(ws);
        ws.terminate();
        continue;
      }
      ws.sendPing();
    }
  }, KEEPALIVE_INTERVAL_MS);
  keepaliveTimer.unref?.();

  const start = () =>
    new Promise((resolve) => {
      server.listen(port, "0.0.0.0", () => {
        const addr = server.address();
        resolve({ port: typeof addr === "object" && addr ? addr.port : port });
      });
    });

  const stop = () =>
    new Promise((resolve) => {
      clearInterval(keepaliveTimer);
      for (const ws of Array.from(sockets)) {
        ws.close(1001, "Server shutting down");
      }
      sockets.clear();
      server.closeAllConnections?.();
      server.close(() => {
        store.close();
        resolve();
      });
    });

  return { server, store, rooms, start, stop };
}

// Run directly when invoked as CLI
if (import.meta.url === `file://${process.argv[1]}`) {
  const srv = createFwServer();
  srv.start().then(({ port }) => {
    console.log(`[LaGram F&W Server] Listening on http://0.0.0.0:${port} (WS path: /ws)`);
  });

  const shutdown = (sig) => {
    console.log(`[LaGram F&W Server] Received ${sig}, shutting down cleanly...`);
    srv.stop().then(() => process.exit(0));
  };
  process.on("SIGTERM", () => shutdown("SIGTERM"));
  process.on("SIGINT", () => shutdown("SIGINT"));
}
