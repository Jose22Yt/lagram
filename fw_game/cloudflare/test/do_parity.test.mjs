import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { DatabaseSync } from "node:sqlite";

const __dirname = dirname(fileURLToPath(import.meta.url));
const cfSrc = join(__dirname, "..", "src", "room_do.mjs");

// Minimal SQLite-backed mock of Cloudflare's Durable Object runtime
class MockWebSocket {
  constructor() {
    this.sent = [];
    this.attachment = null;
    this.closed = false;
  }
  send(data) {
    if (!this.closed) this.sent.push(JSON.parse(data));
  }
  close() {
    this.closed = true;
  }
  serializeAttachment(obj) {
    this.attachment = structuredClone(obj);
  }
  deserializeAttachment() {
    return this.attachment ? structuredClone(this.attachment) : null;
  }
  drain(type, pred = null) {
    const i = this.sent.findIndex((m) => m.type === type && (!pred || pred(m)));
    if (i === -1) return null;
    return this.sent.splice(i, 1)[0];
  }
}

function makeSqlAdapter(db) {
  return {
    exec(query, ...params) {
      if (params.length === 0 && !/^\s*SELECT/i.test(query)) {
        db.exec(query);
        return { toArray: () => [] };
      }
      const stmt = db.prepare(query);
      if (/^\s*SELECT/i.test(query)) {
        return { toArray: () => stmt.all(...params) };
      }
      stmt.run(...params);
      return { toArray: () => [] };
    },
  };
}

// Create a temporary ESM loader shim so "cloudflare:workers" resolves locally without wrangler
const tmp = mkdtempSync(join(tmpdir(), "fw-cf-test-"));
const shimPath = join(tmp, "room_do_node.mjs");
const rawSrc = readFileSync(cfSrc, "utf8")
  .replace('import { DurableObject } from "cloudflare:workers";', "class DurableObject { constructor(ctx, env) { this.ctx = ctx; this.env = env; } }")
  .replace(
    'import levelsMeta from "./levels_meta.json";',
    `const levelsMeta = ${readFileSync(join(__dirname, "..", "src", "levels_meta.json"), "utf8")};`
  );
writeFileSync(shimPath, rawSrc, "utf8");

const { PairRoom, parsePairId } = await import(`file://${shimPath}`);

const dbPath = join(tmp, "do.sqlite");
const db = new DatabaseSync(dbPath);
const sockets = [];
const ctx = {
  storage: { sql: makeSqlAdapter(db) },
  getWebSockets: () => sockets.filter((s) => !s.closed),
  acceptWebSocket: (ws) => sockets.push(ws),
  setWebSocketAutoResponse: () => {},
};

try {
  // 1. Pair ID validation
  assert.deepEqual(parsePairId("fw_2002_1001"), {
    pairId: "fw_1001_2002",
    userA: "1001",
    userB: "2002",
  });
  assert.equal(parsePairId("fw_1001_1001"), null);

  let room = new PairRoom(ctx, {});
  const pairId = "fw_1001_2002";
  room._ensurePair(parsePairId(pairId));

  // 2. Connect 2 players
  const ws1 = new MockWebSocket();
  const ws2 = new MockWebSocket();
  ctx.acceptWebSocket(ws1);
  ctx.acceptWebSocket(ws2);

  await room.webSocketMessage(ws1, JSON.stringify({ type: "hello", pairId, userId: "1001", name: "Luis" }));
  const w1 = ws1.drain("welcome");
  assert.equal(w1.you.role, "fire");
  assert.equal(w1.room.phase, "lobby");

  await room.webSocketMessage(ws2, JSON.stringify({ type: "hello", pairId, userId: "2002", name: "Ana" }));
  const w2 = ws2.drain("welcome");
  assert.equal(w2.you.role, "water");
  assert.equal(w2.partner.online, true);

  // 3. Strict exclusive avatar lock
  await room.webSocketMessage(ws2, JSON.stringify({ type: "select_role", role: "fire" }));
  const taken = ws2.drain("error", (m) => m.code === "role_taken");
  assert.ok(taken, "Partner must NOT steal Fire while Luis is online");

  // 4. Mutual swap request -> accept
  await room.webSocketMessage(ws2, JSON.stringify({ type: "swap_request" }));
  assert.ok(ws1.drain("swap_requested"));
  await room.webSocketMessage(ws1, JSON.stringify({ type: "swap_response", accept: true }));
  const swapped = ws2.drain("lobby_state", (m) => m.swapped === true);
  assert.equal(swapped.roles["2002"], "fire");
  assert.equal(swapped.roles["1001"], "water");

  // 5. Start match & simulate Hibernation wake-up (brand new PairRoom instance over SAME SQLite + sockets!)
  await room.webSocketMessage(ws1, JSON.stringify({ type: "set_ready", ready: true }));
  await room.webSocketMessage(ws2, JSON.stringify({ type: "set_ready", ready: true }));
  assert.ok(ws1.drain("match_started"));
  assert.ok(ws2.drain("match_started"));

  await room.webSocketMessage(ws1, JSON.stringify({ type: "toggle_lever", id: 0, active: true }));
  await room.webSocketMessage(ws2, JSON.stringify({ type: "collect_diamond", id: 0, diamondType: "fire" }));

  // Re-instantiate DO (simulates Cloudflare hibernation wakeup!)
  room = new PairRoom(ctx, {});

  // 6. Quick chat + out-of-order seq drop + completion persistence after wakeup
  await room.webSocketMessage(ws1, JSON.stringify({ type: "quick_chat", presetId: "lever" }));
  const qc = ws2.drain("quick_chat");
  assert.equal(qc.presetId, "lever");
  assert.equal(qc.role, "water");

  await room.webSocketMessage(ws2, JSON.stringify({ type: "player_state", seq: 5, x: 10, y: 20, vx: 4, vy: 0, dir: 1, onGround: true, atGate: false }));
  assert.equal(ws1.drain("player_state").seq, 5);
  await room.webSocketMessage(ws2, JSON.stringify({ type: "player_state", seq: 3, x: 1, y: 20, vx: 0, vy: 0, dir: 1, onGround: true, atGate: false }));
  assert.equal(ws1.drain("player_state"), null, "Stale seq must be dropped after hibernation wakeup!");

  const send = (ws, data) => room.webSocketMessage(ws, JSON.stringify(data));
  await send(ws1, {type: "player_state", seq: 1, atGate: true});
  await send(ws1, {type: "level_complete", timeMs: 500});
  assert.equal(ws2.drain("level_completed"), null);
  await send(ws2, {type: "player_state", seq: 6, atGate: true});
  await send(ws1, {type: "level_complete", timeMs: 28500});
  const done = ws2.drain("level_completed");
  assert.equal(done.level, 1);
  assert.equal(done.nextLevel, 2);
  assert.equal(done.progress.unlockedLevel, 2);
  assert.equal(done.progress.lastLevel, 2);
  assert.equal(done.progress.completedCount, 1);
  assert.equal(done.progress.levels["1"].bestFireDiamonds, 1);

  const attemptId = done.attemptId;
  assert.ok(Number.isInteger(attemptId));
  await send(ws2, {type: "level_complete", attemptId});
  assert.equal(ws2.drain("level_completed"), null);
  await send(ws1, {type: "select_level", level: 2, attemptId});
  room = new PairRoom(ctx, {});
  await send(ws2, {type: "select_level", level: 2, attemptId});
  await send(ws2, {type: "player_died", attemptId});
  for (const ws of [ws1, ws2]) {
    assert.equal(ws.drain("level_loaded").state.attemptId, attemptId + 1);
    assert.equal(ws.drain("level_loaded"), null);
  }
  await send(ws2, {type: "player_state", seq: 99, attemptId, x: 99});
  await send(ws2, {type: "player_state", seq: 7, attemptId: attemptId + 1, x: 3});
  assert.equal(ws1.drain("player_state", m => m.seq >= 7).x, 3);
  await send(ws2, {type: "level_complete", attemptId: attemptId + 1});
  assert.equal(ws2.drain("level_completed"), null);

  // Verify HTTP /api/progress/:pairId works after wakeup
  const resp = await room.fetch(new Request(`https://example.workers.dev/api/progress/${pairId}?pair=${pairId}`));
  const json = await resp.json();
  assert.equal(json.ok, true);
  assert.equal(json.progress.lastLevel, 2);
  assert.equal(json.progress.roles["2002"], "fire");

  // Exercise each transition, including return to level one, with two simultaneous intentions.
  for (let level = 2; level <= 50; level++) {
    const id = attemptId + level - 1;
    for (const ws of [ws1, ws2]) {
      await send(ws, {type: "player_state", seq: level + 10, attemptId: id, atGate: true});
    }
    for (const ws of [ws1, ws2]) {
      await send(ws, {type: "level_complete", attemptId: id, timeMs: 12000});
    }
    const next = level === 50 ? 1 : level + 1;
    for (const ws of [ws1, ws2]) {
      const result = ws.drain("level_completed", m => m.attemptId === id);
      assert.equal(result.nextLevel, next);
      assert.equal(result.progress.completedCount, level);
      await send(ws, {type: "select_level", level: next, attemptId: id});
    }
    for (const ws of [ws1, ws2]) {
      const loaded = ws.drain("level_loaded");
      assert.equal(loaded.level, next);
      assert.equal(loaded.state.attemptId, id + 1);
      assert.equal(ws.drain("level_loaded"), null);
    }
  }
  await send(ws2, {type:"movable_state", id:2, x:1, y:2});
  assert.ok(room.movableLocks.has(2));
  ws2.sent.length = 0;
  await send(ws1, { type: "player_state", seq: 999, x: 999, y: -50, vx: 100, vy: -100, dir: 1, onGround: true, atGate: false });
  const clamped = ws2.drain("player_state");
  assert.equal(clamped.x, 32);
  assert.equal(clamped.y, 0);
  assert.equal(clamped.vx, 25);
  assert.equal(clamped.vy, -25);
  await room.webSocketError(ws2);
  await room.webSocketClose(ws2);
  assert.ok(!room.movableLocks.has(2));
  assert.ok(ws1.drain("partner_status", m=>!m.online));
  assert.equal(ws1.drain("partner_status", m=>!m.online), null);
  await send(ws1, { type: "movable_state", id: 2, x: Number.NaN, y: 5, vx: 0, vy: 0 });
  assert.ok(!room.movableLocks.has(2), "NaN movable_state must be rejected without taking a lock");
  console.log("ALL CLOUDFLARE DURABLE OBJECT PARITY TESTS PASSED!");
} finally {
  db.close();
  rmSync(tmp, { recursive: true, force: true });
}
