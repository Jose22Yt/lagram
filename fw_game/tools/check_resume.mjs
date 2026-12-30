import { test } from "node:test";
import assert from "node:assert/strict";
import { GameNetClient } from "../client/src/net.js";

test("resume accepts fast replies and reconnects only on silence", (t) => {
  t.mock.timers.enable({ apis: ["setTimeout", "setInterval"] });
  globalThis.window = new EventTarget();
  globalThis.WebSocket = class extends EventTarget {
    static OPEN = 1;
    readyState = 1;
    send() {}
    close() { this.readyState = 3; }
  };
  const client = new GameNetClient({ serverUrl: "wss://example.invalid" }, {});
  try {
    client.connect();
    const ws = client.ws;
    ws.dispatchEvent(new Event("open"));
    client.pause();
    client.resume();
    ws.dispatchEvent(new MessageEvent("message", { data: "pong" }));
    // Also simulate the elapsed time measured by performance.now().
    client.lastPongAt = performance.now() - 3090;
    t.mock.timers.tick(3100);
    assert.equal(client.ws, ws);
    client.pause();
    client.resume();
    t.mock.timers.tick(2000);
    client.resume();
    t.mock.timers.tick(1100);
    assert.equal(client.ws, ws);
    t.mock.timers.tick(2000);
    assert.equal(client.ws, null);
  } finally {
    client.dispose();
    delete globalThis.window;
    delete globalThis.WebSocket;
  }
});
