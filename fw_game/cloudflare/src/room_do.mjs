import { DurableObject } from "cloudflare:workers";
import levelsMeta from "./levels_meta.json";

export const MAX_LEVELS = levelsMeta.count || 50;
const META_BY_LEVEL = new Map(levelsMeta.levels.map((l) => [l.n, l]));
const PAIR_RE = /^fw_(\d+)_(\d+)$/;
const QUICK_CHAT_COOLDOWN_MS = 600;
const MOVABLE_LOCK_MS = 220;

export const QUICK_CHAT_PRESETS = Object.freeze({
  up: { emoji: "⬆️", text: "¡Sube!" },
  down: { emoji: "⬇️", text: "¡Baja!" },
  wait: { emoji: "✋", text: "Espera aquí" },
  follow: { emoji: "🏃", text: "¡Sígueme!" },
  got_it: { emoji: "💪", text: "Yo me encargo" },
  lever: { emoji: "🎚️", text: "Activa la palanca" },
  plate: { emoji: "🔘", text: "Pisa el botón" },
  gate: { emoji: "🚪", text: "¡A la puerta!" },
  nice: { emoji: "✨", text: "¡Perfecto!" },
  keep_going: { emoji: "▶️", text: "Continúa" },
  jump_now: { emoji: "🦘", text: "Salta ahora" },
  hold_plate: { emoji: "🔘", text: "Mantén pulsado" },
  push_box: { emoji: "📦", text: "Empuja la caja" },
  lift: { emoji: "🛗", text: "Sube al elevador" },
  my_turn: { emoji: "🤝", text: "Paso primero" },
  cheer: { emoji: "🔥", text: "¡Sigue así!" },
});

export function parsePairId(pairId) {
  if (typeof pairId !== "string") return null;
  const m = PAIR_RE.exec(pairId);
  if (!m) return null;
  const a = Number(m[1]);
  const b = Number(m[2]);
  if (!Number.isSafeInteger(a) || !Number.isSafeInteger(b) || a <= 0 || b <= 0 || a === b) {
    return null;
  }
  const lo = Math.min(a, b);
  const hi = Math.max(a, b);
  return { pairId: `fw_${lo}_${hi}`, userA: String(lo), userB: String(hi) };
}

/**
 * One Durable Object instance per LaGram 1-to-1 chat (pairId = fw_<min>_<max>).
 * Uses embedded SQLite + WebSocket Hibernation API for $0/month free-tier scale.
 */
export class PairRoom extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.movableLocks = new Map();
    this.movablePositions = new Map();
    this._initSchema();
    // Free edge auto-response for text ping/pong without waking the DO
    if (typeof WebSocketRequestResponsePair === "function" && typeof ctx.setWebSocketAutoResponse === "function") {
      ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair("ping", "pong"));
    }
  }

  _initSchema() {
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS pair_info (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        pair_id TEXT NOT NULL,
        user_a TEXT NOT NULL,
        user_b TEXT NOT NULL,
        unlocked_level INTEGER NOT NULL DEFAULT 1,
        last_level INTEGER NOT NULL DEFAULT 1,
        roles_json TEXT NOT NULL DEFAULT '{}',
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS level_records (
        level_num INTEGER PRIMARY KEY,
        completed INTEGER NOT NULL DEFAULT 0,
        best_time_ms INTEGER,
        best_fire_diamonds INTEGER NOT NULL DEFAULT 0,
        best_water_diamonds INTEGER NOT NULL DEFAULT 0,
        completions INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS room_runtime (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        level INTEGER NOT NULL DEFAULT 1,
        phase TEXT NOT NULL DEFAULT 'lobby',
        ready_json TEXT NOT NULL DEFAULT '[]',
        pending_swap_from TEXT,
        levers_json TEXT NOT NULL DEFAULT '{}',
        plates_json TEXT NOT NULL DEFAULT '{}',
        collected_json TEXT NOT NULL DEFAULT '[]',
        fire_count INTEGER NOT NULL DEFAULT 0,
        water_count INTEGER NOT NULL DEFAULT 0,
        attempt_id INTEGER NOT NULL DEFAULT 1,
        completed_attempt_id INTEGER NOT NULL DEFAULT 0,
        started_at INTEGER NOT NULL
      );
    `);
  }

  _ensurePair(parsed) {
    const existing = this.sql.exec("SELECT * FROM pair_info WHERE id = 1").toArray();
    if (existing.length > 0) return existing[0];
    const now = Date.now();
    const roles = { [parsed.userA]: "fire", [parsed.userB]: "water" };
    this.sql.exec(
      "INSERT INTO pair_info (id, pair_id, user_a, user_b, unlocked_level, last_level, roles_json, updated_at) VALUES (1, ?, ?, ?, 1, 1, ?, ?)",
      parsed.pairId,
      parsed.userA,
      parsed.userB,
      JSON.stringify(roles),
      now
    );
    this.sql.exec(
      "INSERT OR IGNORE INTO room_runtime (id, level, phase, ready_json, pending_swap_from, levers_json, plates_json, collected_json, fire_count, water_count, attempt_id, completed_attempt_id, started_at) VALUES (1, 1, 'lobby', '[]', NULL, '{}', '{}', '[]', 0, 0, 1, 0, ?)",
      now
    );
    return this.sql.exec("SELECT * FROM pair_info WHERE id = 1").toArray()[0];
  }

  _getPairRow() {
    const rows = this.sql.exec("SELECT * FROM pair_info WHERE id = 1").toArray();
    return rows.length > 0 ? rows[0] : null;
  }

  _getRuntime() {
    const rows = this.sql.exec("SELECT * FROM room_runtime WHERE id = 1").toArray();
    if (rows.length === 0) {
      const now = Date.now();
      this.sql.exec(
        "INSERT INTO room_runtime (id, level, phase, ready_json, pending_swap_from, levers_json, plates_json, collected_json, fire_count, water_count, attempt_id, completed_attempt_id, started_at) VALUES (1, 1, 'lobby', '[]', NULL, '{}', '{}', '[]', 0, 0, 1, 0, ?)",
        now
      );
      return this._getRuntime();
    }
    const r = rows[0];
    return {
      level: r.level,
      phase: r.phase,
      ready: new Set(JSON.parse(r.ready_json || "[]")),
      pendingSwapFrom: r.pending_swap_from || null,
      levers: JSON.parse(r.levers_json || "{}"),
      plates: JSON.parse(r.plates_json || "{}"),
      collectedDiamonds: new Set(JSON.parse(r.collected_json || "[]")),
      fireCount: r.fire_count,
      waterCount: r.water_count,
      attemptId: r.attempt_id,
      completedAttemptId: r.completed_attempt_id,
      startedAt: r.started_at,
    };
  }

  _saveRuntime(rt) {
    this.sql.exec(
      `UPDATE room_runtime SET
        level = ?, phase = ?, ready_json = ?, pending_swap_from = ?,
        levers_json = ?, plates_json = ?, collected_json = ?,
        fire_count = ?, water_count = ?, attempt_id = ?, completed_attempt_id = ?, started_at = ?
      WHERE id = 1`,
      rt.level,
      rt.phase,
      JSON.stringify(Array.from(rt.ready)),
      rt.pendingSwapFrom,
      JSON.stringify(rt.levers),
      JSON.stringify(rt.plates),
      JSON.stringify(Array.from(rt.collectedDiamonds)),
      rt.fireCount,
      rt.waterCount,
      rt.attemptId,
      rt.completedAttemptId,
      rt.startedAt
    );
  }

  _resetLevelState(rt) {
    rt.levers = {};
    rt.plates = {};
    rt.collectedDiamonds = new Set();
    rt.fireCount = 0;
    rt.waterCount = 0;
    rt.attemptId += 1;
    rt.startedAt = Date.now();
    this.movableLocks.clear();
    this.movablePositions.clear();
    for (const sock of this.ctx.getWebSockets()) {
      const att = this._getAtt(sock);
      if (att) {
        att.atGate = false;
        att.plates = {};
        att.completionMs = null;
        att.attemptId = rt.attemptId;
        this._setAtt(sock, att);
      }
    }
  }

  _formatProgress(row) {
    const roles = JSON.parse(row.roles_json || "{}");
    const recs = this.sql.exec("SELECT * FROM level_records ORDER BY level_num ASC").toArray();
    const levels = {};
    let completedCount = 0;
    for (const r of recs) {
      if (r.completed) completedCount += 1;
      levels[String(r.level_num)] = {
        completed: Boolean(r.completed),
        bestTimeMs: r.best_time_ms,
        bestFireDiamonds: r.best_fire_diamonds,
        bestWaterDiamonds: r.best_water_diamonds,
        completions: r.completions,
      };
    }
    return {
      pairId: row.pair_id,
      unlockedLevel: row.unlocked_level,
      lastLevel: row.last_level,
      completedCount,
      totalLevels: MAX_LEVELS,
      roles,
      levels,
      updatedAt: row.updated_at,
    };
  }

  _exportState(rt, plates = {}) {
    return {
      attemptId: rt.attemptId,
      completed: rt.completedAttemptId === rt.attemptId,
      levers: rt.levers,
      plates,
      collectedDiamonds: Array.from(rt.collectedDiamonds),
      fireCount: rt.fireCount,
      waterCount: rt.waterCount,
      startedAt: rt.startedAt,
      movables: Object.fromEntries(this.movablePositions),
    };
  }

  _getAtt(ws) {
    try {
      return ws.deserializeAttachment() || null;
    } catch {
      return null;
    }
  }

  _setAtt(ws, obj) {
    try {
      ws.serializeAttachment(obj);
    } catch {
      // ignore
    }
  }

  _send(ws, obj) {
    try {
      ws.send(JSON.stringify(obj));
    } catch {
      // ignore closed socket
    }
  }

  _broadcast(obj, exceptUserId = null) {
    const raw = JSON.stringify(obj);
    for (const sock of this.ctx.getWebSockets()) {
      const att = this._getAtt(sock);
      if (exceptUserId && att && att.userId === exceptUserId) continue;
      if (!att || att.replaced) continue;
      try {
        sock.send(raw);
      } catch {
        // ignore
      }
    }
  }

  _findPlayerSocket(userId, exclude = null) {
    for (const sock of this.ctx.getWebSockets()) {
      if (sock === exclude) continue;
      const att = this._getAtt(sock);
      if (att && !att.replaced && att.userId === userId) return { ws: sock, att };
    }
    return null;
  }

  _getRole(pairRow, userId) {
    const roles = JSON.parse(pairRow.roles_json || "{}");
    return roles[userId] || (userId === pairRow.user_a ? "fire" : "water");
  }

  _saveRoles(roles) {
    this.sql.exec("UPDATE pair_info SET roles_json = ?, updated_at = ? WHERE id = 1", JSON.stringify(roles), Date.now());
  }

  _saveLastLevel(levelNum) {
    this.sql.exec("UPDATE pair_info SET last_level = ?, updated_at = ? WHERE id = 1", levelNum, Date.now());
  }

  _recordCompletion(levelNum, timeMs, fireDiamonds, waterDiamonds) {
    const now = Date.now();
    const row = this._getPairRow();
    const nextLevel = Math.min(MAX_LEVELS, levelNum + 1);
    const nextUnlocked = Math.max(row.unlocked_level, nextLevel);
    const safeTime = Number.isFinite(timeMs) && timeMs > 0 ? Math.round(timeMs) : null;

    this.sql.exec(
      `INSERT INTO level_records (level_num, completed, best_time_ms, best_fire_diamonds, best_water_diamonds, completions, updated_at)
       VALUES (?, 1, ?, ?, ?, 1, ?)
       ON CONFLICT(level_num) DO UPDATE SET
         completed = 1,
         best_time_ms = CASE
           WHEN level_records.best_time_ms IS NULL THEN excluded.best_time_ms
           WHEN excluded.best_time_ms IS NULL THEN level_records.best_time_ms
           ELSE MIN(level_records.best_time_ms, excluded.best_time_ms)
         END,
         best_fire_diamonds = MAX(level_records.best_fire_diamonds, excluded.best_fire_diamonds),
         best_water_diamonds = MAX(level_records.best_water_diamonds, excluded.best_water_diamonds),
         completions = level_records.completions + 1,
         updated_at = excluded.updated_at`,
      levelNum,
      safeTime,
      Math.max(0, Math.round(fireDiamonds || 0)),
      Math.max(0, Math.round(waterDiamonds || 0)),
      now
    );
    this.sql.exec(
      "UPDATE pair_info SET unlocked_level = ?, last_level = ?, updated_at = ? WHERE id = 1",
      nextUnlocked,
      nextLevel,
      now
    );
    return this._formatProgress(this._getPairRow());
  }

  async fetch(request) {
    const url = new URL(request.url);
    const pairParam = url.searchParams.get("pair") || "";
    const parsed = parsePairId(pairParam);

    if (url.pathname.startsWith("/api/progress/")) {
      if (!parsed) {
        return Response.json({ ok: false, error: "pair_id inválido" }, { status: 400 });
      }
      const row = this._getPairRow();
      const progress = row
        ? this._formatProgress(row)
        : {
            pairId: parsed.pairId,
            unlockedLevel: 1,
            lastLevel: 1,
            completedCount: 0,
            totalLevels: MAX_LEVELS,
            roles: { [parsed.userA]: "fire", [parsed.userB]: "water" },
            levels: {},
          };
      return Response.json({ ok: true, progress });
    }

    if (request.headers.get("Upgrade") !== "websocket") {
      return new Response("Expected WebSocket Upgrade", { status: 426 });
    }
    if (!parsed) {
      return Response.json({ ok: false, error: "Missing or invalid ?pair=fw_<a>_<b>" }, { status: 400 });
    }

    this._ensurePair(parsed);
    const pair = new WebSocketPair();
    const clientWs = pair[0];
    const serverWs = pair[1];
    this.ctx.acceptWebSocket(serverWs, [parsed.pairId]);
    return new Response(null, { status: 101, webSocket: clientWs });
  }

  async webSocketMessage(ws, raw) {
    if (typeof raw !== "string") return;
    let msg;
    try {
      msg = JSON.parse(raw);
    } catch {
      this._send(ws, { type: "error", code: "bad_json", message: "JSON inválido" });
      return;
    }
    if (!msg || typeof msg !== "object") return;

    if (msg.type === "ping") {
      this._send(ws, { type: "pong", t: msg.t ?? 0, serverTime: Date.now() });
      return;
    }

    const pairRow = this._getPairRow();
    if (!pairRow) {
      this._send(ws, { type: "error", code: "no_room", message: "Sala no inicializada." });
      return;
    }

    if (msg.type === "hello") {
      const parsed = parsePairId(msg.pairId || pairRow.pair_id);
      const userId = String(msg.userId || "").trim();
      if (!parsed || parsed.pairId !== pairRow.pair_id || (userId !== pairRow.user_a && userId !== pairRow.user_b)) {
        this._send(ws, {
          type: "error",
          code: "invalid_pair",
          message: "Identificador de chat inválido para partida 1 a 1.",
        });
        return;
      }

      const safeName = String(msg.name || "Jugador").slice(0, 32).trim() || "Jugador";
      // Replace any previous socket for the same user cleanly (handoff 4G <-> Wi-Fi)
      for (const oldSock of this.ctx.getWebSockets()) {
        if (oldSock === ws) continue;
        const oldAtt = this._getAtt(oldSock);
        if (oldAtt && oldAtt.userId === userId) {
          this._setAtt(oldSock, { ...oldAtt, replaced: true });
          try {
            oldSock.close(1000, "Replaced by new session");
          } catch {
            // ignore
          }
        }
      }

      const att = { userId, name: safeName, atGate: false, lastSeq: -1, lastQcAt: 0 };
      const rt = this._getRuntime();
      att.attemptId = rt.attemptId;
      this._setAtt(ws, att);
      const otherId = userId === pairRow.user_a ? pairRow.user_b : pairRow.user_a;
      const other = this._findPlayerSocket(otherId);
      if (other && rt.completedAttemptId === rt.attemptId) {
        att.completionMs = other.att.completionMs;
        this._setAtt(ws, att);
      }
      const onlineCount = other ? 2 : 1;

      if (onlineCount === 1) {
        rt.phase = "lobby";
        rt.ready.clear();
        rt.pendingSwapFrom = null;
        if (
          Number.isInteger(msg.requestedLevel) &&
          msg.requestedLevel >= 1 &&
          msg.requestedLevel <= pairRow.unlocked_level
        ) {
          if (rt.level !== msg.requestedLevel) {
            rt.level = msg.requestedLevel;
            this._resetLevelState(rt);
          }
        } else if (!rt.level || rt.level < 1 || rt.level > MAX_LEVELS) {
          rt.level = Math.min(MAX_LEVELS, pairRow.last_level || pairRow.unlocked_level || 1);
        }
      }
      this._saveRuntime(rt);

      const progress = this._formatProgress(pairRow);
      this._send(ws, {
        type: "welcome",
        quickChatVersion: 2,
        room: {
          pairId: pairRow.pair_id,
          level: rt.level,
          phase: rt.phase,
          ready: Array.from(rt.ready),
          state: { ...this._exportState(rt, other?.att.plates), completionMs: att.completionMs },
        },
        progress,
        you: {
          userId,
          name: safeName,
          role: this._getRole(pairRow, userId),
        },
        partner: {
          userId: otherId,
          name: other ? other.att.name : null,
          online: Boolean(other),
        },
      });

      this._broadcast(
        {
          type: "partner_status",
          userId,
          name: safeName,
          online: true,
          ready: Array.from(rt.ready),
          phase: rt.phase,
        },
        userId
      );
      return;
    }

    const att = this._getAtt(ws);
    if (!att || !att.userId) {
      this._send(ws, { type: "error", code: "not_joined", message: "Envía 'hello' primero." });
      return;
    }

    // Keep the movement path free of extra SQLite reads after hibernation.
    if (att.replaced) return;
    if (msg.attemptId != null && msg.attemptId !== (att.attemptId ?? this._getRuntime().attemptId)) return;
    const userId = att.userId;
    const otherId = userId === pairRow.user_a ? pairRow.user_b : pairRow.user_a;
    const other = this._findPlayerSocket(otherId);
    const myRole = this._getRole(pairRow, userId);

    // Fast-path real-time position relay (no SQLite writes!)
    if (msg.type === "player_state") {
      const seq = Number.isInteger(msg.seq) ? msg.seq : 0;
      if (seq > 0 && seq <= att.lastSeq) return;
      const px = Number.isFinite(msg.x) ? Math.max(0, Math.min(32, msg.x)) : 0;
      const py = Number.isFinite(msg.y) ? Math.max(0, Math.min(32, msg.y)) : 0;
      const pvx = Number.isFinite(msg.vx) ? Math.max(-25, Math.min(25, msg.vx)) : 0;
      const pvy = Number.isFinite(msg.vy) ? Math.max(-25, Math.min(25, msg.vy)) : 0;
      if (seq > 0 || Boolean(msg.atGate) !== att.atGate) {
        att.lastSeq = seq > 0 ? seq : att.lastSeq;
        att.atGate = Boolean(msg.atGate);
        this._setAtt(ws, att);
      }
      this._broadcast(
        {
          type: "player_state",
          attemptId: att.attemptId,
          userId,
          role: myRole,
          seq,
          ts: Date.now(),
          x: px,
          y: py,
          vx: pvx,
          vy: pvy,
          dir: msg.dir === -1 ? -1 : 1,
          onGround: Boolean(msg.onGround),
          atGate: Boolean(msg.atGate),
        },
        userId
      );
      return;
    }

    if (msg.type === "movable_state") {
      const id = Number(msg.id);
      if (!Number.isInteger(id) || id < 0 || id > 255 || !Number.isFinite(msg.x) || !Number.isFinite(msg.y)) return;
      const mx = Math.max(0, Math.min(32, msg.x));
      const my = Math.max(0, Math.min(32, msg.y));
      const mvx = Number.isFinite(msg.vx) ? Math.max(-25, Math.min(25, msg.vx)) : 0;
      const mvy = Number.isFinite(msg.vy) ? Math.max(-25, Math.min(25, msg.vy)) : 0;
      const now = Date.now();
      const lock = this.movableLocks.get(id);
      if (lock && lock.by !== userId && now - lock.at < MOVABLE_LOCK_MS) return;
      this.movableLocks.set(id, { by: userId, at: now });
      this.movablePositions.set(String(id), { x: mx, y: my });
      this._broadcast(
        {
          type: "movable_state",
          attemptId: att.attemptId,
          id,
          x: mx,
          y: my,
          vx: mvx,
          vy: mvy,
        },
        userId
      );
      return;
    }

    const rt = this._getRuntime();

    switch (msg.type) {
      case "select_level": {
        const lv = Number(msg.level);
        if (!Number.isInteger(lv) || lv < 1 || lv > Math.min(MAX_LEVELS, pairRow.unlocked_level)) {
          this._send(ws, {
            type: "error",
            code: "level_locked",
            message: "Ese nivel todavía no está desbloqueado para este chat.",
          });
          return;
        }
        rt.level = lv;
        rt.ready.clear();
        this._resetLevelState(rt);
        this._saveLastLevel(lv);
        this._saveRuntime(rt);
        this._broadcast({
          type: "level_loaded",
          level: rt.level,
          phase: rt.phase,
          ready: Array.from(rt.ready),
          state: this._exportState(rt),
        });
        break;
      }

      case "select_role": {
        const desired = msg.role === "water" ? "water" : msg.role === "fire" ? "fire" : null;
        if (!desired) return;
        const roles = JSON.parse(pairRow.roles_json || "{}");
        if (myRole === desired) {
          this._broadcast({
            type: "lobby_state",
            level: rt.level,
            phase: rt.phase,
            roles,
            ready: Array.from(rt.ready),
          });
          return;
        }
        // Strict exclusive avatar locking when partner is online
        if (other) {
          const desiredLabel = desired === "fire" ? "Fuego" : "Agua";
          this._send(ws, {
            type: "error",
            code: "role_taken",
            message: `${other.att.name} ya tiene ${desiredLabel}. Usa "Pedir cambio" para intercambiar.`,
          });
          return;
        }
        const opposite = desired === "fire" ? "water" : "fire";
        const nextRoles = { [userId]: desired, [otherId]: opposite };
        this._saveRoles(nextRoles);
        rt.ready.delete(userId);
        this._saveRuntime(rt);
        this._broadcast({
          type: "lobby_state",
          level: rt.level,
          phase: rt.phase,
          roles: nextRoles,
          ready: Array.from(rt.ready),
          swapped: false,
        });
        break;
      }

      case "swap_request": {
        if (!other) {
          this._send(ws, {
            type: "error",
            code: "partner_offline",
            message: "Tu contacto no está conectado para intercambiar personaje.",
          });
          return;
        }
        rt.pendingSwapFrom = userId;
        this._saveRuntime(rt);
        const wantRole = myRole === "fire" ? "water" : "fire";
        this._send(other.ws, {
          type: "swap_requested",
          fromUserId: userId,
          fromName: att.name,
          wantRole,
        });
        this._send(ws, { type: "swap_pending", toName: other.att.name });
        break;
      }

      case "swap_response": {
        if (rt.pendingSwapFrom !== otherId) return;
        rt.pendingSwapFrom = null;
        if (msg.accept === true) {
          const nextRoles = {
            [pairRow.user_a]: this._getRole(pairRow, pairRow.user_a) === "fire" ? "water" : "fire",
            [pairRow.user_b]: this._getRole(pairRow, pairRow.user_b) === "fire" ? "water" : "fire",
          };
          this._saveRoles(nextRoles);
          rt.ready.clear();
          this._resetLevelState(rt);
          this._saveRuntime(rt);
          this._broadcast({
            type: "lobby_state",
            level: rt.level,
            phase: rt.phase,
            roles: nextRoles,
            ready: Array.from(rt.ready),
            swapped: true,
            state: this._exportState(rt),
            by: userId,
          });
        } else {
          this._saveRuntime(rt);
          if (other) {
            this._send(other.ws, { type: "swap_declined", byName: att.name });
          }
        }
        break;
      }

      case "swap_roles": {
        if (other) {
          if (rt.pendingSwapFrom === otherId) {
            rt.pendingSwapFrom = null;
            const nextRoles = {
              [pairRow.user_a]: this._getRole(pairRow, pairRow.user_a) === "fire" ? "water" : "fire",
              [pairRow.user_b]: this._getRole(pairRow, pairRow.user_b) === "fire" ? "water" : "fire",
            };
            this._saveRoles(nextRoles);
            rt.ready.clear();
            this._resetLevelState(rt);
            this._saveRuntime(rt);
            this._broadcast({
              type: "lobby_state",
              level: rt.level,
              phase: rt.phase,
              roles: nextRoles,
              ready: Array.from(rt.ready),
              swapped: true,
              state: this._exportState(rt),
              by: userId,
            });
          } else {
            rt.pendingSwapFrom = userId;
            this._saveRuntime(rt);
            this._send(other.ws, {
              type: "swap_requested",
              fromUserId: userId,
              fromName: att.name,
              wantRole: myRole === "fire" ? "water" : "fire",
            });
            this._send(ws, { type: "swap_pending", toName: other.att.name });
          }
          return;
        }
        const nextRoles = {
          [pairRow.user_a]: this._getRole(pairRow, pairRow.user_a) === "fire" ? "water" : "fire",
          [pairRow.user_b]: this._getRole(pairRow, pairRow.user_b) === "fire" ? "water" : "fire",
        };
        this._saveRoles(nextRoles);
        rt.ready.clear();
        this._resetLevelState(rt);
        this._saveRuntime(rt);
        this._broadcast({
          type: "roles_updated",
          roles: nextRoles,
          level: rt.level,
          phase: rt.phase,
          ready: Array.from(rt.ready),
          state: this._exportState(rt),
        });
        break;
      }

      case "set_ready": {
        rt.pendingSwapFrom = null;
        if (Boolean(msg.ready)) rt.ready.add(userId);
        else rt.ready.delete(userId);

        if (other && rt.ready.has(pairRow.user_a) && rt.ready.has(pairRow.user_b)) {
          rt.phase = "playing";
          this._resetLevelState(rt);
          this._saveRuntime(rt);
          this._broadcast({
            type: "match_started",
            level: rt.level,
            roles: JSON.parse(pairRow.roles_json || "{}"),
            state: this._exportState(rt),
          });
        } else {
          this._saveRuntime(rt);
          this._broadcast({
            type: "lobby_state",
            level: rt.level,
            phase: rt.phase,
            roles: JSON.parse(pairRow.roles_json || "{}"),
            ready: Array.from(rt.ready),
          });
        }
        break;
      }

      case "open_lobby": {
        rt.phase = "lobby";
        rt.ready.clear();
        rt.pendingSwapFrom = null;
        this._saveRuntime(rt);
        this._broadcast({
          type: "lobby_state",
          level: rt.level,
          phase: rt.phase,
          roles: JSON.parse(pairRow.roles_json || "{}"),
          ready: Array.from(rt.ready),
        });
        break;
      }

      case "quick_chat": {
        const presetId = typeof msg.presetId === "string" ? msg.presetId : "";
        if (!Object.hasOwn(QUICK_CHAT_PRESETS, presetId)) {
          this._send(ws, { type: "error", code: "bad_preset", message: "Mensaje rápido no válido." });
          return;
        }
        const now = Date.now();
        if (att.lastQcAt && now - att.lastQcAt < QUICK_CHAT_COOLDOWN_MS) {
          this._send(ws, { type: "error", code: "rate_limited", message: "Espera un momento antes de enviar otro mensaje." });
          return;
        }
        att.lastQcAt = now;
        this._setAtt(ws, att);
        const preset = QUICK_CHAT_PRESETS[presetId];
        this._broadcast({
          type: "quick_chat",
          attemptId: att.attemptId,
          presetId,
          userId,
          role: myRole,
          name: att.name,
          text: preset.text,
          emoji: preset.emoji,
          ts: now,
        });
        break;
      }

      case "toggle_lever": {
        const id = Number(msg.id);
        if (!Number.isInteger(id)) return;
        const active = Boolean(msg.active);
        rt.levers[String(id)] = active;
        this._saveRuntime(rt);
        this._broadcast({ type: "lever_updated", attemptId: rt.attemptId, id, active, by: userId });
        break;
      }

      case "plate_state": {
        const id = Number(msg.id);
        if (!Number.isInteger(id)) return;
        const active = Boolean(msg.active);
        const plates = att.plates ??= {};
        if (id < 0 || id > 255 || Boolean(plates[id]) === active) return;
        if (active) plates[id] = true;
        else delete plates[id];
        this._setAtt(ws, att);
        this._broadcast({ type: "plate_updated", attemptId: rt.attemptId, id, active, by: userId }, userId);
        break;
      }

      case "collect_diamond": {
        const id = Number(msg.id);
        if (!Number.isInteger(id) || id < 0 || rt.collectedDiamonds.has(id)) return;
        const dtype = msg.diamondType === "water" ? "water" : "fire";
        const meta = META_BY_LEVEL.get(rt.level);
        if (meta) {
          if (dtype === "fire" && rt.fireCount >= meta.fireDiamonds) return;
          if (dtype === "water" && rt.waterCount >= meta.waterDiamonds) return;
        }
        rt.collectedDiamonds.add(id);
        if (dtype === "fire") rt.fireCount += 1;
        else rt.waterCount += 1;
        this._saveRuntime(rt);
        this._broadcast({
          type: "diamond_collected", attemptId: rt.attemptId,
          id,
          by: userId,
          diamondType: dtype,
          fireCount: rt.fireCount,
          waterCount: rt.waterCount,
        });
        break;
      }

      case "player_died":
      case "restart_level": {
        this._resetLevelState(rt);
        this._saveRuntime(rt);
        this._broadcast({
          type: "level_reset",
          reason: msg.type === "player_died" ? String(msg.reason || "hazard").slice(0, 24) : "manual",
          by: userId,
          attemptId: rt.attemptId,
        });
        break;
      }

      case "level_complete": {
        if (!other || rt.completedAttemptId === rt.attemptId) return;
        if (rt.phase !== "playing" || !att.atGate || !other.att.atGate) return;
        const now = Date.now();
        const timeMs = Math.max(100, Number(msg.timeMs) || now - rt.startedAt);
        const meta = META_BY_LEVEL.get(rt.level);
        const fireCount = meta ? Math.min(rt.fireCount, meta.fireDiamonds) : rt.fireCount;
        const waterCount = meta ? Math.min(rt.waterCount, meta.waterDiamonds) : rt.waterCount;
        const completedLevel = rt.level;
        rt.completedAttemptId = rt.attemptId;
        this._setAtt(ws, { ...att, completionMs: timeMs });
        this._setAtt(other.ws, { ...other.att, completionMs: timeMs });
        this._saveRuntime(rt);
        const progress = this._recordCompletion(completedLevel, timeMs, fireCount, waterCount);
        const nextLevel = completedLevel >= MAX_LEVELS ? 1 : completedLevel + 1;
        this._broadcast({
          type: "level_completed",
          attemptId: rt.attemptId,
          level: completedLevel,
          nextLevel,
          timeMs,
          fireCount,
          waterCount,
          progress,
        });
        break;
      }

      default:
        this._send(ws, { type: "error", code: "unknown_type", message: `Tipo desconocido: ${msg.type}` });
    }
  }

  async webSocketClose(ws) {
    const att = this._getAtt(ws);
    if (!att || att.replaced) return;
    // Error and close may both fire. Never let a retired socket evict its replacement.
    this._setAtt(ws, {...att, replaced: true});
    if (this._findPlayerSocket(att.userId, ws)) return;
    for (const [id, lock] of this.movableLocks) {
      if (lock.by === att.userId) this.movableLocks.delete(id);
    }
    const rt = this._getRuntime();
    rt.ready.delete(att.userId);
    rt.pendingSwapFrom = null;
    this._saveRuntime(rt);
    this._broadcast(
      {
        type: "partner_status",
        userId: att.userId,
        name: att.name,
        online: false,
        ready: Array.from(rt.ready),
        phase: rt.phase,
      },
      att.userId
    );
  }

  async webSocketError(ws) {
    await this.webSocketClose(ws);
  }
}
