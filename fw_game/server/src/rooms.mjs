import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = dirname(fileURLToPath(import.meta.url));
const levelsMeta = JSON.parse(readFileSync(join(__dirname, "levels_meta.json"), "utf8"));
export const MAX_LEVELS = levelsMeta.count || 50;
const META_BY_LEVEL = new Map(levelsMeta.levels.map((l) => [l.n, l]));

const PAIR_RE = /^fw_(\d+)_(\d+)$/;
const MOVABLE_LOCK_MS = 220;
const QUICK_CHAT_COOLDOWN_MS = 600;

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

export class RoomManager {
  constructor(store) {
    this.store = store;
    this.rooms = new Map();
    this.totalConnections = 0;
  }

  getRoomCount() {
    return this.rooms.size;
  }

  getConnectionCount() {
    return this.totalConnections;
  }

  attachClient(ws) {
    this.totalConnections++;
    let session = null; // { pairId, userId, name, room }

    const detach = () => {
      this.totalConnections = Math.max(0, this.totalConnections - 1);
      if (!session) return;
      const { room, userId } = session;
      const entry = room.players.get(userId);
      if (entry && entry.ws === ws) {
        room.players.delete(userId);
        for (const [id, lock] of room.movableLocks) {
          if (lock.by === userId) room.movableLocks.delete(id);
        }
        room.ready.delete(userId);
        room.pendingSwapFrom = null;
        this._broadcast(room, {
          type: "partner_status",
          userId,
          name: entry.name,
          online: false,
          ready: Array.from(room.ready),
          phase: room.phase,
        });
      }
      if (room.players.size === 0) {
        this.rooms.delete(room.pairId);
      }
      session = null;
    };

    const handleMessage = (msg) => {
      if (msg.type === "ping") {
        ws.sendJson({ type: "pong", t: msg.t ?? 0, serverTime: Date.now() });
        return;
      }

      if (msg.type === "hello") {
        if (session) detach();
        const parsed = parsePairId(msg.pairId);
        const userId = String(msg.userId || "").trim();
        if (!parsed || (userId !== parsed.userA && userId !== parsed.userB)) {
          ws.sendJson({
            type: "error",
            code: "invalid_pair",
            message: "Identificador de chat inválido para partida 1 a 1.",
          });
          return;
        }

        const safeName = String(msg.name || "Jugador").slice(0, 32).trim() || "Jugador";
        const room = this._getOrCreateRoom(parsed);
        const prev = room.players.get(userId);
        room.players.set(userId, { userId, name: safeName, ws, plates: {}, atGate: false, lastSeq: -1 });
        if (prev && prev.ws !== ws) {
          prev.ws.close(1000, "Replaced by new session");
        }
        room.ready.delete(userId);
        session = { pairId: parsed.pairId, userId, name: safeName, room };

        if (
          Number.isInteger(msg.requestedLevel) &&
          msg.requestedLevel >= 1 &&
          msg.requestedLevel <= room.unlockedLevel &&
          room.players.size === 1
        ) {
          room.level = msg.requestedLevel;
          this._resetLevelState(room);
        }

        // Entering a room with 2 players starts cleanly in the pre-game lobby if not already playing
        if (room.players.size === 1) {
          room.phase = "lobby";
        }

        const otherId = userId === parsed.userA ? parsed.userB : parsed.userA;
        const other = room.players.get(otherId);
        const progress = this.store.getProgress(room.pairId);

        ws.sendJson({
          type: "welcome",
          quickChatVersion: 2,
          room: {
            pairId: room.pairId,
            level: room.level,
            phase: room.phase,
            ready: Array.from(room.ready),
            state: this._exportState(room, other?.plates),
          },
          progress,
          you: {
            userId,
            name: safeName,
            role: this._getRole(room, userId),
          },
          partner: {
            userId: otherId,
            name: other ? other.name : null,
            online: Boolean(other),
          },
        });

        this._broadcastExcept(room, userId, {
          type: "partner_status",
          userId,
          name: safeName,
          online: true,
          ready: Array.from(room.ready),
          phase: room.phase,
        });
        return;
      }

      if (!session) {
        ws.sendJson({ type: "error", code: "not_joined", message: "Envía 'hello' primero." });
        return;
      }

      const { room, userId } = session;
      if (room.players.get(userId)?.ws !== ws) return;
      if (msg.attemptId != null && msg.attemptId !== room.attemptId) return;
      const otherId = userId === room.userA ? room.userB : room.userA;
      const myRole = this._getRole(room, userId);

      // Fast-path hot loop: zero SQLite calls!
      if (msg.type === "player_state") {
        const entry = room.players.get(userId);
        const seq = Number.isInteger(msg.seq) ? msg.seq : 0;
        const px = Number.isFinite(msg.x) ? Math.max(0, Math.min(32, msg.x)) : 0;
        const py = Number.isFinite(msg.y) ? Math.max(0, Math.min(32, msg.y)) : 0;
        const pvx = Number.isFinite(msg.vx) ? Math.max(-25, Math.min(25, msg.vx)) : 0;
        const pvy = Number.isFinite(msg.vy) ? Math.max(-25, Math.min(25, msg.vy)) : 0;
        if (entry) {
          if (seq > 0 && seq <= entry.lastSeq) return;
          if (seq > 0) entry.lastSeq = seq;
          entry.atGate = Boolean(msg.atGate);
        }
        this._broadcastExcept(room, userId, {
          type: "player_state",
          attemptId: room.attemptId,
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
        });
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
        const lock = room.movableLocks.get(id);
        if (lock && lock.by !== userId && now - lock.at < MOVABLE_LOCK_MS) {
          return;
        }
        room.movableLocks.set(id, { by: userId, at: now });
        room.movablePositions.set(id, { x: mx, y: my });
        this._broadcastExcept(room, userId, {
          type: "movable_state",
          attemptId: room.attemptId,
          id,
          x: mx,
          y: my,
          vx: mvx,
          vy: mvy,
        });
        return;
      }

      switch (msg.type) {
        case "select_level": {
          const lv = Number(msg.level);
          if (!Number.isInteger(lv) || lv < 1 || lv > Math.min(MAX_LEVELS, room.unlockedLevel)) {
            ws.sendJson({
              type: "error",
              code: "level_locked",
              message: "Ese nivel todavía no está desbloqueado para este chat.",
            });
            return;
          }
          room.level = lv;
          room.ready.clear();
          this.store.saveLastLevel(room.pairId, lv);
          this._resetLevelState(room);
          this._broadcast(room, {
            type: "level_loaded",
            level: room.level,
            phase: room.phase,
            ready: Array.from(room.ready),
            state: this._exportState(room),
          });
          break;
        }

        case "select_role": {
          const desired = msg.role === "water" ? "water" : msg.role === "fire" ? "fire" : null;
          if (!desired) return;
          if (myRole === desired) {
            this._broadcastLobby(room);
            return;
          }
          // STRICT exclusive avatar locking: never steal an online partner's role
          if (room.players.has(otherId)) {
            const other = room.players.get(otherId);
            const otherName = other?.name || "Tu compañero";
            ws.sendJson({
              type: "error",
              code: "role_taken",
              message: `${otherName} ya tiene ${desired === "fire" ? "Fuego" : "Agua"}. Usa "Pedir cambio" para intercambiar.`,
            });
            return;
          }
          const opposite = desired === "fire" ? "water" : "fire";
          const nextRoles = { [userId]: desired, [otherId]: opposite };
          room.roles = nextRoles;
          room.ready.delete(userId);
          this.store.saveRoles(room.pairId, nextRoles);
          this._broadcastLobby(room, { swapped: false, by: userId });
          break;
        }

        case "swap_request": {
          this._handleSwapRequest(room, userId, otherId, ws);
          break;
        }

        case "swap_response": {
          if (room.pendingSwapFrom !== otherId) {
            return;
          }
          room.pendingSwapFrom = null;
          const other = room.players.get(otherId);
          const entry = room.players.get(userId);
          if (msg.accept === true) {
            this._executeRoleSwap(room, otherId);
          } else if (other) {
            other.ws.sendJson({
              type: "swap_declined",
              byName: entry?.name || "Jugador",
            });
          }
          break;
        }

        case "swap_roles": {
          if (room.players.has(otherId)) {
            if (room.pendingSwapFrom === otherId) {
              room.pendingSwapFrom = null;
              this._executeRoleSwap(room, otherId);
            } else {
              this._handleSwapRequest(room, userId, otherId, ws);
            }
            return;
          }
          const curA = this._getRole(room, room.userA);
          const nextRoles =
            curA === "fire"
              ? { [room.userA]: "water", [room.userB]: "fire" }
              : { [room.userA]: "fire", [room.userB]: "water" };
          room.roles = nextRoles;
          room.ready.clear();
          this.store.saveRoles(room.pairId, nextRoles);
          this._resetLevelState(room);
          this._broadcast(room, {
            type: "roles_updated",
            roles: nextRoles,
            level: room.level,
            phase: room.phase,
            ready: Array.from(room.ready),
            state: this._exportState(room),
          });
          break;
        }

        case "quick_chat": {
          const presetId = typeof msg.presetId === "string" ? msg.presetId.trim() : "";
          const preset = Object.hasOwn(QUICK_CHAT_PRESETS, presetId)
            ? QUICK_CHAT_PRESETS[presetId]
            : null;
          if (!preset) {
            ws.sendJson({
              type: "error",
              code: "bad_preset",
              message: "Mensaje rápido no válido.",
            });
            return;
          }
          const now = Date.now();
          const lastAt = room.quickChatAt.get(userId) || 0;
          if (now - lastAt < QUICK_CHAT_COOLDOWN_MS) {
            ws.sendJson({
              type: "error",
              code: "rate_limited",
              message: "Espera un momento antes de enviar otro mensaje rápido.",
            });
            return;
          }
          room.quickChatAt.set(userId, now);
          const entry = room.players.get(userId);
          this._broadcast(room, {
            type: "quick_chat",
            attemptId: room.attemptId,
            presetId,
            userId,
            role: myRole,
            name: entry?.name || "Jugador",
            text: preset.text,
            emoji: preset.emoji,
            ts: now,
          });
          break;
        }

        case "set_ready": {
          room.pendingSwapFrom = null;
          const wantReady = Boolean(msg.ready);
          if (wantReady) room.ready.add(userId);
          else room.ready.delete(userId);

          if (room.players.size === 2 && room.ready.has(room.userA) && room.ready.has(room.userB)) {
            room.phase = "playing";
            this._resetLevelState(room);
            this._broadcast(room, {
              type: "match_started",
              level: room.level,
              roles: room.roles,
              state: this._exportState(room),
            });
          } else {
            this._broadcastLobby(room);
          }
          break;
        }

        case "open_lobby": {
          room.phase = "lobby";
          room.ready.clear();
          this._broadcastLobby(room);
          break;
        }

        case "toggle_lever": {
          const id = Number(msg.id);
          if (!Number.isInteger(id)) return;
          const active = Boolean(msg.active);
          room.levers.set(id, active);
          this._broadcast(room, {
            type: "lever_updated", attemptId: room.attemptId,
            id,
            active,
            by: userId,
          });
          break;
        }

        case "plate_state": {
          const id = Number(msg.id);
          if (!Number.isInteger(id)) return;
          const active = Boolean(msg.active);
          const plates = room.players.get(userId).plates;
          if (id < 0 || id > 255 || Boolean(plates[id]) === active) return;
          if (active) plates[id] = true;
          else delete plates[id];
          this._broadcastExcept(room, userId, { type: "plate_updated", attemptId: room.attemptId, id, active, by: userId });
          break;
        }

        case "collect_diamond": {
          const id = Number(msg.id);
          if (!Number.isInteger(id) || id < 0 || room.collectedDiamonds.has(id)) return;
          const dtype = msg.diamondType === "water" ? "water" : "fire";
          const meta = META_BY_LEVEL.get(room.level);
          if (meta) {
            if (dtype === "fire" && room.fireCount >= meta.fireDiamonds) return;
            if (dtype === "water" && room.waterCount >= meta.waterDiamonds) return;
          }
          room.collectedDiamonds.add(id);
          if (dtype === "fire") room.fireCount++;
          else room.waterCount++;
          this._broadcast(room, {
            type: "diamond_collected", attemptId: room.attemptId,
            id,
            by: userId,
            diamondType: dtype,
            fireCount: room.fireCount,
            waterCount: room.waterCount,
          });
          break;
        }

        case "player_died":
        case "restart_level": {
          this._resetLevelState(room);
          this._broadcast(room, {
            type: "level_reset",
            reason: msg.type === "player_died" ? String(msg.reason || "hazard").slice(0, 24) : "manual",
            by: userId,
            attemptId: room.attemptId,
          });
          break;
        }

        case "level_complete": {
          if (room.completedAttemptId === room.attemptId || room.phase !== "playing") return;
          if (!room.players.get(userId)?.atGate || !room.players.get(otherId)?.atGate) return;
          const now = Date.now();
          const timeMs = Math.max(100, Number(msg.timeMs) || now - room.startedAt);
          const meta = META_BY_LEVEL.get(room.level);
          const fireCount = meta ? Math.min(room.fireCount, meta.fireDiamonds) : room.fireCount;
          const waterCount = meta ? Math.min(room.waterCount, meta.waterDiamonds) : room.waterCount;
          const completedLevel = room.level;
          room.completedAttemptId = room.attemptId;
          room.completionMs = timeMs;

          const updated = this.store.recordCompletion(
            room.pairId,
            completedLevel,
            MAX_LEVELS,
            timeMs,
            fireCount,
            waterCount
          );
          room.unlockedLevel = updated.unlockedLevel;
          const nextLevel = completedLevel >= MAX_LEVELS ? 1 : completedLevel + 1;
          this._broadcast(room, {
            type: "level_completed",
            attemptId: room.attemptId,
            level: completedLevel,
            nextLevel,
            timeMs,
            fireCount,
            waterCount,
            progress: updated,
          });
          break;
        }

        default:
          ws.sendJson({ type: "error", code: "unknown_type", message: `Tipo desconocido: ${msg.type}` });
      }
    };

    return { handleMessage, detach };
  }

  _handleSwapRequest(room, userId, otherId, ws) {
    const other = room.players.get(otherId);
    if (!other) {
      ws.sendJson({
        type: "error",
        code: "partner_offline",
        message: "Tu compañero debe estar en línea para intercambiar personaje.",
      });
      return;
    }
    const entry = room.players.get(userId);
    const fromName = entry?.name || "Jugador";
    const otherRole = this._getRole(room, otherId);
    room.pendingSwapFrom = userId;
    other.ws.sendJson({
      type: "swap_requested",
      fromUserId: userId,
      fromName,
      wantRole: otherRole,
    });
    ws.sendJson({
      type: "swap_pending",
      toName: other.name,
    });
  }

  _executeRoleSwap(room, requestedBy) {
    const curA = this._getRole(room, room.userA);
    const nextRoles =
      curA === "fire"
        ? { [room.userA]: "water", [room.userB]: "fire" }
        : { [room.userA]: "fire", [room.userB]: "water" };
    room.roles = nextRoles;
    room.ready.clear();
    this.store.saveRoles(room.pairId, nextRoles);
    this._resetLevelState(room);
    this._broadcastLobby(room, { swapped: true, by: requestedBy, state: this._exportState(room) });
  }

  _getRole(room, userId) {
    return room.roles[userId] || (userId === room.userA ? "fire" : "water");
  }

  _getOrCreateRoom(parsed) {
    let room = this.rooms.get(parsed.pairId);
    if (!room) {
      const progress = this.store.getOrCreatePair(parsed.pairId, parsed.userA, parsed.userB);
      room = {
        pairId: parsed.pairId,
        userA: parsed.userA,
        userB: parsed.userB,
        roles: { ...progress.roles },
        unlockedLevel: progress.unlockedLevel,
        level: Math.min(MAX_LEVELS, progress.lastLevel || progress.unlockedLevel || 1),
        phase: "lobby",
        ready: new Set(),
        pendingSwapFrom: null,
        quickChatAt: new Map(),
        players: new Map(),
        levers: new Map(),
        movableLocks: new Map(),
        movablePositions: new Map(),
        collectedDiamonds: new Set(),
        fireCount: 0,
        waterCount: 0,
        attemptId: 1,
        completedAttemptId: 0,
        startedAt: Date.now(),
      };
      this.rooms.set(parsed.pairId, room);
    }
    return room;
  }

  _resetLevelState(room) {
    room.levers.clear();
    room.movableLocks.clear();
    room.movablePositions.clear();
    room.collectedDiamonds.clear();
    room.fireCount = 0;
    room.waterCount = 0;
    room.attemptId++;
    room.startedAt = Date.now();
    for (const p of room.players.values()) {
      p.atGate = false;
      p.plates = {};
    }
  }

  _exportState(room, plates = {}) {
    return {
      attemptId: room.attemptId,
      completed: room.completedAttemptId === room.attemptId,
      completionMs: room.completedAttemptId === room.attemptId ? room.completionMs : null,
      levers: Object.fromEntries(room.levers),
      movables: Object.fromEntries(room.movablePositions),
      plates,
      collectedDiamonds: Array.from(room.collectedDiamonds),
      fireCount: room.fireCount,
      waterCount: room.waterCount,
      startedAt: room.startedAt,
    };
  }

  _broadcastLobby(room, extra = {}) {
    this._broadcast(room, {
      type: "lobby_state",
      level: room.level,
      phase: room.phase,
      roles: room.roles,
      ready: Array.from(room.ready),
      ...extra,
    });
  }

  _broadcast(room, payload) {
    for (const p of room.players.values()) {
      p.ws.sendJson(payload);
    }
  }

  _broadcastExcept(room, exceptUserId, payload) {
    for (const [uid, p] of room.players.entries()) {
      if (uid !== exceptUserId) p.ws.sendJson(payload);
    }
  }
}
