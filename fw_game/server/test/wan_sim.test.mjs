import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createFwServer } from "../src/server.mjs";

const tmp = mkdtempSync(join(tmpdir(), "fw-wan-"));
const dbPath = join(tmp, "wan.db");
const srv = createFwServer({ port: 0, dbPath });

const delay = (ms) => new Promise((r) => setTimeout(r, ms));

async function run() {
  const { port } = await srv.start();
  const wsBase = `ws://127.0.0.1:${port}/ws`;
  const pairId = "fw_500001_900002";

  const openWanClient = (userId, name, oneWayDelayMs) =>
    new Promise((resolve, reject) => {
      const ws = new WebSocket(wsBase);
      const inbox = [];
      ws.addEventListener("message", async (ev) => {
        const msg = JSON.parse(ev.data);
        await delay(oneWayDelayMs);
        inbox.push(msg);
      });
      ws.addEventListener("open", () => {
        const send = (obj) => setTimeout(() => ws.readyState === 1 && ws.send(JSON.stringify(obj)), oneWayDelayMs);
        send({ type: "hello", pairId, userId, name });
        resolve({
          ws,
          send,
          waitFor(type, pred = null, timeoutMs = 4000) {
            const deadline = Date.now() + timeoutMs;
            return new Promise((res, rej) => {
              const check = () => {
                const i = inbox.findIndex((m) => m.type === type && (!pred || pred(m)));
                if (i !== -1) return res(inbox.splice(i, 1)[0]);
                if (Date.now() > deadline) return rej(new Error(`WAN timeout waiting for ${type}`));
                setTimeout(check, 15);
              };
              check();
            });
          },
        });
      });
      ws.addEventListener("error", reject);
    });

  // Simulate Colombia <-> Spain (~110 ms one-way = ~220 ms RTT)
  const pBogota = await openWanClient("500001", "Camila", 55);
  const w1 = await pBogota.waitFor("welcome");
  assert.equal(w1.you.role, "fire");

  const pMadrid = await openWanClient("900002", "Mateo", 65);
  const w2 = await pMadrid.waitFor("welcome");
  assert.equal(w2.you.role, "water");
  assert.equal(w2.partner.online, true);

  // Ready & start across ~240ms RTT
  pBogota.send({ type: "set_ready", ready: true });
  pMadrid.send({ type: "set_ready", ready: true });
  const m1 = await pBogota.waitFor("match_started");
  const m2 = await pMadrid.waitFor("match_started");
  const attemptId = m1.state.attemptId;
  assert.equal(attemptId, m2.state.attemptId);

  // Simulate silent reconnect (4G -> Wi-Fi handoff) from Bogota while old socket is still open
  const pBogota2 = await openWanClient("500001", "Camila", 55);
  const reWelcome = await pBogota2.waitFor("welcome");
  assert.equal(reWelcome.room.phase, "playing");
  assert.equal(reWelcome.room.state.attemptId, attemptId, "Must preserve active attemptId on handoff reconnect!");
  assert.equal(reWelcome.partner.online, true);

  // Verify old socket termination did NOT mark Camila offline to Mateo!
  await delay(250);
  pBogota2.send({ type: "quick_chat", presetId: "wait" });
  const qc = await pMadrid.waitFor("quick_chat");
  assert.equal(qc.presetId, "wait");
  assert.equal(qc.userId, "500001");

  // Verify out-of-order WAN packets (seq 10 arrives before seq 8)
  pBogota2.send({ type: "player_state", seq: 10, x: 9.2, y: 29.0, vx: 6.0, vy: 0, dir: 1, onGround: true, atGate: false });
  const st10 = await pMadrid.waitFor("player_state", (m) => m.seq === 10);
  assert.equal(st10.x, 9.2);

  let gotOld = false;
  pBogota2.ws.send(JSON.stringify({ type: "player_state", seq: 8, x: 1.0, y: 29.0, vx: 0, vy: 0, dir: 1, onGround: true, atGate: false }));
  await delay(200);
  try {
    await pMadrid.waitFor("player_state", (m) => m.seq === 8, 120);
    gotOld = true;
  } catch {
    gotOld = false;
  }
  assert.equal(gotOld, false, "Stale out-of-order packet must be dropped!");

  // Verify health endpoint reports protocol 3
  const health = await fetch(`http://127.0.0.1:${port}/health`).then((r) => r.json());
  assert.equal(health.ok, true);
  assert.equal(health.protocol, 3);
  assert.equal(health.connections, 2, "Replaced ghost socket must not inflate connection count!");

  pBogota2.ws.close();
  pMadrid.ws.close();
  console.log("ALL CROSS-COUNTRY WAN SIMULATION TESTS PASSED!");
}

try {
  await run();
} finally {
  await srv.stop();
  rmSync(tmp, { recursive: true, force: true });
}
