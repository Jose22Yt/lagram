import assert from "node:assert/strict";
import { mkdtempSync, rmSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { ProgressStore } from "../src/db.mjs";
import { QUICK_CHAT_PRESETS } from "../src/rooms.mjs";
import { createFwServer } from "../src/server.mjs";

const tmp = mkdtempSync(join(tmpdir(), "fw-test-"));
const dbPath = join(tmp, "test.db");
const legacyDbPath = join(tmp, "legacy.db");
const srv = createFwServer({ port: 0, dbPath });

function waitClose(ws) {
  if (ws.readyState === WebSocket.CLOSED) return Promise.resolve();
  return new Promise((resolve) => {
    ws.addEventListener("close", resolve, { once: true });
    ws.close();
  });
}

async function run() {
  // 0. Legacy SQLite migration check (pairs table without last_level)
  {
    const legacy = new DatabaseSync(legacyDbPath);
    legacy.exec(`
      CREATE TABLE pairs (
        pair_id TEXT PRIMARY KEY,
        unlocked_level INTEGER NOT NULL DEFAULT 1,
        roles_json TEXT NOT NULL DEFAULT '{}',
        updated_at INTEGER NOT NULL
      );
      INSERT INTO pairs (pair_id, unlocked_level, roles_json, updated_at)
      VALUES ('fw_10_20', 3, '{"10":"water","20":"fire"}', 12345);
    `);
    legacy.close();

    const migrated = new ProgressStore(legacyDbPath);
    const prog = migrated.getProgress("fw_10_20");
    assert.equal(prog.unlockedLevel, 3);
    assert.equal(prog.lastLevel, 1);
    assert.equal(prog.completedCount, 0);
    assert.equal(prog.totalLevels, 50);
    assert.equal(prog.roles["10"], "water");
    migrated.saveLastLevel("fw_10_20", 2);
    assert.equal(migrated.getProgress("fw_10_20").lastLevel, 2);
    migrated.close();
  }

  const protocol = JSON.parse(readFileSync(new URL("../../shared/protocol.json", import.meta.url)));
  assert.equal(protocol.quickChatPresets.length, 16);
  assert.deepEqual(QUICK_CHAT_PRESETS, Object.fromEntries(protocol.quickChatPresets.map(({id,...preset}) => [id,preset])));

  const { port } = await srv.start();
  const httpBase = `http://127.0.0.1:${port}`;
  const wsBase = `ws://127.0.0.1:${port}/ws`;

  // 1. Health endpoint
  const health = await fetch(`${httpBase}/health`).then((r) => r.json());
  assert.equal(health.ok, true);
  assert.equal(health.levels, 50);

  const connect = (userId, name, pairId) =>
    new Promise((resolve, reject) => {
      const ws = new WebSocket(wsBase);
      const msgs = [];
      ws.addEventListener("message", (ev) => {
        msgs.push(JSON.parse(ev.data));
      });
      ws.addEventListener("open", () => {
        ws.send(JSON.stringify({ type: "hello", pairId, userId, name }));
        resolve({
          ws,
          waitFor(type, pred = null) {
            return new Promise((res, rej) => {
              const idx = msgs.findIndex((m) => m.type === type && (!pred || pred(m)));
              if (idx !== -1) {
                const [found] = msgs.splice(idx, 1);
                return res(found);
              }
              const timer = setTimeout(() => rej(new Error(`Timeout waiting for ${type}`)), 3000);
              const onMsg = (ev) => {
                const parsed = JSON.parse(ev.data);
                if (parsed.type === type && (!pred || pred(parsed))) {
                  clearTimeout(timer);
                  ws.removeEventListener("message", onMsg);
                  msgs.pop(); // The capture listener already queued this same event.
                  res(parsed);
                }
              };
              ws.addEventListener("message", onMsg);
            });
          },
        });
      });
      ws.addEventListener("error", reject);
    });

  const pairId = "fw_1001_2002";

  // 2. Offline role choice: p1 connects alone and switches cleanly to water
  const p1 = await connect("1001", "Luis", pairId);
  const w1 = await p1.waitFor("welcome");
  assert.equal(w1.you.role, "fire");
  assert.equal(w1.room.phase, "lobby");
  assert.equal(w1.partner.online, false);
  assert.equal(w1.progress.lastLevel, 1);
  assert.equal(w1.progress.completedCount, 0);
  assert.equal(w1.progress.totalLevels, 50);

  p1.ws.send(JSON.stringify({ type: "select_role", role: "water" }));
  const offLobby = await p1.waitFor("lobby_state", (m) => m.roles["1001"] === "water");
  assert.equal(offLobby.roles["2002"], "fire");
  assert.equal(offLobby.swapped, false);

  // p2 joins -> gets assigned fire
  const p2 = await connect("2002", "Ana", pairId);
  const w2 = await p2.waitFor("welcome");
  assert.equal(w2.you.role, "fire");
  assert.equal(w2.partner.online, true);
  assert.equal(w2.partner.name, "Luis");

  // 3. STRICT exclusive role lock: even when partner is NOT ready, select_role must reject with role_taken
  p1.ws.send(JSON.stringify({ type: "select_role", role: "fire" }));
  const takenErr = await p1.waitFor("error", (m) => m.code === "role_taken");
  assert.equal(takenErr.code, "role_taken");
  assert.match(takenErr.message, /Ana ya tiene Fuego/);

  // 4. Mutual swap request: decline flow
  p1.ws.send(JSON.stringify({ type: "swap_request" }));
  const req1 = await p2.waitFor("swap_requested");
  const pend1 = await p1.waitFor("swap_pending");
  assert.equal(req1.fromUserId, "1001");
  assert.equal(req1.fromName, "Luis");
  assert.equal(req1.wantRole, "fire");
  assert.equal(pend1.toName, "Ana");

  p2.ws.send(JSON.stringify({ type: "swap_response", accept: false }));
  const declined = await p1.waitFor("swap_declined");
  assert.equal(declined.byName, "Ana");

  // Verify swap_roles while online routes safely to swap_request instead of stealing
  p1.ws.send(JSON.stringify({ type: "swap_roles" }));
  const req2 = await p2.waitFor("swap_requested");
  const pend2 = await p1.waitFor("swap_pending");
  assert.equal(req2.fromUserId, "1001");
  assert.equal(pend2.toName, "Ana");

  // Mutual swap request: accept flow clears ready & swaps atomically
  p2.ws.send(JSON.stringify({ type: "swap_response", accept: true }));
  const sw1 = await p1.waitFor("lobby_state", (m) => m.swapped === true && m.roles["1001"] === "fire");
  const sw2 = await p2.waitFor("lobby_state", (m) => m.swapped === true && m.roles["2002"] === "water");
  assert.deepEqual(sw1.ready, []);
  assert.equal(sw2.roles["2002"], "water");

  // 5. Both ready -> match_started!
  p2.ws.send(JSON.stringify({ type: "set_ready", ready: true }));
  await p1.waitFor("lobby_state", (m) => m.ready.includes("2002"));
  p1.ws.send(JSON.stringify({ type: "set_ready", ready: true }));
  const start1 = await p1.waitFor("match_started");
  const start2 = await p2.waitFor("match_started");
  assert.equal(start1.level, 1);
  assert.equal(start2.roles["1001"], "fire");
  assert.equal(start2.roles["2002"], "water");

  // 6. Quick chat: invalid preset -> bad_preset, valid -> broadcast to both, immediate repeat -> rate_limited
  p1.ws.send(JSON.stringify({ type: "quick_chat", presetId: "not_a_real_preset" }));
  const badPreset = await p1.waitFor("error", (m) => m.code === "bad_preset");
  assert.equal(badPreset.code, "bad_preset");

  p1.ws.send(JSON.stringify({ type: "quick_chat", presetId: "lever" }));
  const qc1 = await p1.waitFor("quick_chat");
  const qc2 = await p2.waitFor("quick_chat");
  assert.equal(qc1.presetId, "lever");
  assert.equal(qc1.userId, "1001");
  assert.equal(qc1.role, "fire");
  assert.equal(qc1.name, "Luis");
  assert.equal(qc1.emoji, "🎚️");
  assert.equal(qc1.text, "Activa la palanca");
  assert.equal(qc2.presetId, "lever");
  assert.equal(typeof qc2.ts, "number");

  // Rate-limit within 600ms
  p1.ws.send(JSON.stringify({ type: "quick_chat", presetId: "wait" }));
  const rlErr = await p1.waitFor("error", (m) => m.code === "rate_limited");
  assert.equal(rlErr.code, "rate_limited");

  // 7. Real-time sequenced player_state relay
  p1.ws.send(
    JSON.stringify({ type: "player_state", seq: 2, x: 4.5, y: 29.0, vx: 6.2, vy: 0, dir: 1, onGround: true, atGate: false })
  );
  const st = await p2.waitFor("player_state");
  assert.equal(st.seq, 2);
  assert.equal(st.x, 4.5);
  assert.equal(st.role, "fire");

  // Out-of-order stale packet (seq=1 < seq=2) must be dropped!
  let gotStale = false;
  const staleListener = (ev) => {
    const m = JSON.parse(ev.data);
    if (m.type === "player_state" && m.seq === 1) gotStale = true;
  };
  p2.ws.addEventListener("message", staleListener);
  p1.ws.send(
    JSON.stringify({ type: "player_state", seq: 1, x: 1.0, y: 29.0, vx: 0, vy: 0, dir: 1, onGround: true, atGate: false })
  );
  await new Promise((r) => setTimeout(r, 80));
  p2.ws.removeEventListener("message", staleListener);
  assert.equal(gotStale, false);

  // 8. Lever + diamond + completion -> SQLite persistence
  p1.ws.send(JSON.stringify({ type: "toggle_lever", id: 0, active: true }));
  const lev = await p2.waitFor("lever_updated");
  assert.equal(lev.active, true);
  assert.equal(lev.attemptId, start1.state.attemptId);
  p1.ws.send(JSON.stringify({ type: "plate_state", id: 0, active: true }));
  const plate = await p2.waitFor("plate_updated");
  assert.equal(plate.attemptId, start1.state.attemptId);

  p1.ws.send(JSON.stringify({ type: "collect_diamond", id: 0, diamondType: "fire" }));
  const dm = await p2.waitFor("diamond_collected");
  assert.equal(dm.fireCount, 1);
  assert.equal(dm.attemptId, start1.state.attemptId);

  p1.ws.send(JSON.stringify({ type: "player_state", seq: 3, atGate: true }));
  await p2.waitFor("player_state", m => m.atGate);
  p2.ws.send(JSON.stringify({ type: "level_complete", timeMs: 1000 }));
  p2.ws.send(JSON.stringify({ type: "player_state", seq: 1, atGate: true }));
  p2.ws.send(JSON.stringify({ type: "level_complete", timeMs: 31250 }));
  const done1 = await p1.waitFor("level_completed");
  assert.equal(done1.level, 1);
  assert.equal(done1.nextLevel, 2);
  assert.equal(done1.progress.unlockedLevel, 2);
  assert.equal(done1.progress.lastLevel, 2);
  assert.equal(done1.progress.completedCount, 1);
  assert.equal(done1.progress.totalLevels, 50);

  // 9. REST persistence check
  const prog = await fetch(`${httpBase}/api/progress/${pairId}`).then((r) => r.json());
  assert.equal(prog.ok, true);
  assert.equal(prog.progress.unlockedLevel, 2);
  assert.equal(prog.progress.lastLevel, 2);
  assert.equal(prog.progress.completedCount, 1);
  assert.equal(prog.progress.totalLevels, 50);
  assert.equal(prog.progress.levels["1"].bestTimeMs, 31250);
  assert.equal(prog.progress.roles["1001"], "fire");

  // 10. Reject locked level
  p1.ws.send(JSON.stringify({ type: "select_level", level: 5 }));
  const err = await p1.waitFor("error", (m) => m.code === "level_locked");
  assert.equal(err.code, "level_locked");

  const attemptId = done1.attemptId;
  assert.equal(attemptId, start1.state.attemptId);
  for (const player of [p1, p2]) {
    player.ws.send(JSON.stringify({ type: "select_level", level: 2, attemptId }));
  }
  for (const player of [p1, p2]) {
    const loaded = await player.waitFor("level_loaded");
    assert.equal(loaded.level, 2);
    assert.equal(loaded.state.attemptId, attemptId + 1);
  }
  p1.ws.send(JSON.stringify({ type: "player_state", seq: 10, attemptId, x: 99 }));
  p1.ws.send(JSON.stringify({ type: "player_state", seq: 4, attemptId: attemptId + 1, x: 3 }));
  assert.equal((await p2.waitFor("player_state")).x, 3);

  // 11. Disconnect both -> room destroyed -> reconnect restores lastLevel === 2
  await Promise.all([waitClose(p1.ws), waitClose(p2.ws)]);
  await new Promise((r) => setTimeout(r, 30));
  assert.equal(srv.rooms.getRoomCount(), 0);

  const p1Re = await connect("1001", "Luis", pairId);
  const w1Re = await p1Re.waitFor("welcome");
  assert.equal(w1Re.room.level, 2);
  assert.equal(w1Re.progress.lastLevel, 2);

  // Selecting level 1 persists lastLevel = 1 across another full room destroy + reconnect
  p1Re.ws.send(JSON.stringify({ type: "select_level", level: 1 }));
  const loaded1 = await p1Re.waitFor("level_loaded");
  assert.equal(loaded1.level, 1);
  await waitClose(p1Re.ws);
  await new Promise((r) => setTimeout(r, 30));
  assert.equal(srv.rooms.getRoomCount(), 0);

  const p2Re = await connect("2002", "Ana", pairId);
  const w2Re = await p2Re.waitFor("welcome");
  assert.equal(w2Re.room.level, 1);
  assert.equal(w2Re.progress.lastLevel, 1);
  assert.equal(w2Re.progress.unlockedLevel, 2);

  await waitClose(p2Re.ws);
  console.log("ALL V3 SERVER SMOKE TESTS PASSED!");
}

try {
  await run();
} finally {
  await srv.stop();
  rmSync(tmp, { recursive: true, force: true });
}
