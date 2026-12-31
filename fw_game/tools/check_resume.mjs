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

test("stalled joins recover, paused clients stay asleep and welcome cancels timeout", (t) => {
  t.mock.timers.enable({ apis: ["setTimeout", "setInterval"] });
  globalThis.window = new EventTarget();
  globalThis.WebSocket = class extends EventTarget {
    static OPEN = 1;
    static CONNECTING = 0;
    readyState = 0;
    send() {}
    close() { this.readyState = 3; }
  };
  const client = new GameNetClient({serverUrl: "wss://example.invalid"}, {});
  try {
    client.connect();
    const first = client.ws;
    client.pause();
    t.mock.timers.tick(9000);
    assert.equal(first.readyState, 0);
    client.resume();
    t.mock.timers.tick(8000);
    assert.equal(first.readyState, 3);
    t.mock.timers.tick(800);
    const second = client.ws;
    second.readyState = 1;
    second.dispatchEvent(new Event("open"));
    second.dispatchEvent(new MessageEvent("message", {data:"pong"}));
    t.mock.timers.tick(8000);
    assert.equal(second.readyState, 3);
    t.mock.timers.tick(1200);
    const third = client.ws;
    third.readyState = 1;
    third.dispatchEvent(new Event("open"));
    third.dispatchEvent(new MessageEvent("message", {data:'{"type":"welcome"}'}));
    t.mock.timers.tick(9000);
    assert.equal(client.ws, third);
    assert.equal(client.connected, true);
  } finally {
    client.dispose();
    delete globalThis.window;
    delete globalThis.WebSocket;
  }
});
