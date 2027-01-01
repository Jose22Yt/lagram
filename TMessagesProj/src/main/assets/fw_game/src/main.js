import {
  closeGame,
  getBridgeContext,
  haptic,
  loadLocalCache,
  saveLocalCache,
  sendInviteToChat,
  toggleOrientation,
} from "./bridge.js";
import { SoundFX } from "./audio.js";
import { createControls } from "./controls.js";
import { GameNetClient } from "./net.js";
import {
  createWorld,
  stepDoors,
  stepLocalPlayer,
  stepMovables,
  stepPlates,
} from "./physics.js";
import { GameRenderer } from "./renderer.js";

const $ = (id) => document.getElementById(id);

const ctx = getBridgeContext();
const IS_EN = ctx.lang === "en";
const T = (es, en) => (IS_EN ? en : es);
document.documentElement.setAttribute("data-theme", ctx.theme);
document.documentElement.setAttribute("lang", IS_EN ? "en" : "es");

const QUICK_CHAT_PRESETS = [
  { id: "keep_going", emoji: "▶️", text: T("Continúa", "Continue") },
  { id: "jump_now", emoji: "🦘", text: T("Salta ahora", "Jump now"), v2: true },
  { id: "hold_plate", emoji: "🔘", text: T("Mantén pulsado", "Hold the button"), v2: true },
  { id: "push_box", emoji: "📦", text: T("Empuja la caja", "Push the box"), v2: true },
  { id: "lift", emoji: "🛗", text: T("Sube al elevador", "Get on the lift"), v2: true },
  { id: "my_turn", emoji: "🤝", text: T("Paso primero", "I’ll go first"), v2: true },
  { id: "up", emoji: "⬆️", text: T("¡Sube!", "Go up!") },
  { id: "down", emoji: "⬇️", text: T("¡Baja!", "Go down!") },
  { id: "wait", emoji: "✋", text: T("Espera aquí", "Wait here") },
  { id: "follow", emoji: "🏃", text: T("¡Sígueme!", "Follow me!") },
  { id: "got_it", emoji: "💪", text: T("Yo me encargo", "I got this") },
  { id: "lever", emoji: "🎚️", text: T("Activa la palanca", "Flip the lever") },
  { id: "plate", emoji: "🔘", text: T("Pisa el botón", "Step on the button") },
  { id: "gate", emoji: "🚪", text: T("¡A la puerta!", "To the door!") },
  { id: "cheer", emoji: "🔥", text: T("¡Sigue así!", "Keep going!"), v2: true },
  { id: "nice", emoji: "✨", text: T("¡Perfecto!", "Nice!") },
];

const elOverlayVictory = $("overlay-victory");
const elOverlayLevels = $("overlay-levels");
const elQuickChatPanel = $("quick-chat-panel");
const elOverlayLobby = $("overlay-lobby");

const sfx = new SoundFX();
const savedMute = loadLocalCache("muted", false);
sfx.setEnabled(!savedMute);

const renderer = new GameRenderer($("game-canvas"));

const state = {
  levels: [],
  progress: loadLocalCache(`prog_${ctx.pairId}`, {
    pairId: ctx.pairId,
    unlockedLevel: 1,
    lastLevel: 1,
    completedCount: 0,
    roles: {},
    levels: {},
  }),
  myRole: "fire",
  phase: "lobby", // 'lobby' | 'playing'
  readyIds: new Set(),
  partnerOnline: false,
  partnerName: ctx.peerName,
  serverConnected: false,
  world: null,
  levelNum: 1,
  practicingWhileWaiting: false,
  completedSent: false,
  pendingSwapFrom: null, // { fromUserId, fromName, wantRole }
  swapPending: false,
  lastNetSend: 0,
  lastSentX: NaN,
  lastSentY: NaN,
  lastDirSent: 1,
  lastGroundSent: false,
  lastGateSent: false,
  lastAttemptId: 0,
  lastQcSent: -Infinity,
  extendedChat: false,
  seq: 0,
  lastRemoteSeq: -1,
  remoteTarget: null,
  movableTargets: new Map(),
  movingMovables: new Set(),
  lastActivityAt: performance.now(),
  rttMs: null,
  toastTimer: null,
  needsStaticFrame: true,
};

let minimized = false;
function isOverlayBlocking() {
  if (minimized) return true;
  return (
    isLobbyVisible() ||
    !elOverlayVictory.classList.contains("hidden") ||
    !elOverlayLevels.classList.contains("hidden") ||
    !elQuickChatPanel.classList.contains("hidden")
  );
}

const controls = createControls({
  btnLeft: $("btn-left"),
  btnRight: $("btn-right"),
  btnJump: $("btn-jump"),
  onInteract: () => { markActive(); sfx.unlock(); },
  isBlocked: isOverlayBlocking,
});

function showToast(text, ms = 2200) {
  const el = $("toast");
  el.textContent = text;
  el.classList.remove("hidden");
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => el.classList.add("hidden"), ms);
}

function persistProgress() {
  const completedCount = Object.values(state.progress.levels || {}).filter((x) => x?.completed).length;
  state.progress.completedCount = completedCount;
  state.progress.lastLevel = state.levelNum;
  saveLocalCache(`prog_${ctx.pairId}`, state.progress);
}

function updateSoundIcon() {
  $("icon-sound-on").classList.toggle("hidden", !sfx.enabled);
  $("icon-sound-off").classList.toggle("hidden", sfx.enabled);
}

function updatePingUi() {
  const el = $("ping-text");
  if (state.rttMs === null || !state.serverConnected) {
    el.classList.add("hidden");
    return;
  }
  el.classList.remove("hidden", "good", "mid", "bad");
  el.textContent = `${state.rttMs} ms`;
  if (state.rttMs < 80) el.classList.add("good");
  else if (state.rttMs < 180) el.classList.add("mid");
  else el.classList.add("bad");
}

function isLobbyVisible() {
  return (
    state.phase === "lobby" &&
    !state.practicingWhileWaiting &&
    elOverlayVictory.classList.contains("hidden") &&
    elOverlayLevels.classList.contains("hidden")
  );
}

function updateSwapBanner() {
  const banner = $("swap-banner");
  if (!state.pendingSwapFrom) {
    banner.classList.add("hidden");
    return;
  }
  const wantLabel = state.pendingSwapFrom.wantRole === "fire" ? T("Fuego", "Fire") : T("Agua", "Water");
  $("swap-banner-text").textContent = IS_EN
    ? `${state.pendingSwapFrom.fromName} wants to swap to ${wantLabel}`
    : `${state.pendingSwapFrom.fromName} pide cambiar contigo a ${wantLabel}`;
  banner.classList.remove("hidden");
}

function updateHud() {
  const w = state.world;
  if (!w) return;
  $("hud-level").textContent = `${T("Nivel", "Level")} ${w.level.n}`;
  $("fire-count").textContent = `${w.fireCount}/${w.totalFireDiamonds}`;
  $("water-count").textContent = `${w.waterCount}/${w.totalWaterDiamonds}`;

  const roleBadge = $("role-badge");
  roleBadge.classList.toggle("fire", state.myRole === "fire");
  roleBadge.classList.toggle("water", state.myRole === "water");
  const roleBase = state.myRole === "fire" ? T("Tú: Fuego", "You: Fire") : T("Tú: Agua", "You: Water");
  roleBadge.textContent = state.partnerOnline ? roleBase : `${roleBase} ⇄`;

  const dot = $("partner-dot");
  dot.classList.toggle("online", state.partnerOnline);
  dot.classList.toggle("offline", !state.partnerOnline);
  $("partner-status-text").textContent = state.partnerOnline
    ? T("En línea", "Online")
    : T("Esperando", "Waiting");

  $("conn-badge").textContent = ctx.serverUrl ? T("Reconectando…", "Reconnecting…") : T("Sin conexión", "Offline");
  $("conn-badge").classList.toggle("hidden", state.serverConnected);
  updatePingUi();

  // Lobby exclusive avatar cards & saved progress
  const myFirst = (ctx.myName || T("Tú", "You")).split(" ")[0];
  const peerFirst = (state.partnerName || T("Contacto", "Contact")).split(" ")[0];
  const peerRole = state.myRole === "fire" ? "water" : "fire";
  const meReady = state.readyIds.has(ctx.myUserId);
  const peerReady = state.readyIds.has(ctx.peerUserId);

  const completed = state.progress.completedCount || Object.values(state.progress.levels || {}).filter((x) => x?.completed).length;
  $("lobby-pair-badge").textContent = `${myFirst} & ${peerFirst}`;
  $("btn-lobby-level").textContent = `${T("Nv.", "Lv.")} ${w.level.n}/${state.levels.length || 50}`;
  $("lobby-subtitle").textContent =
    completed > 0
      ? T(
          `Cada uno usa un personaje único · ${completed} niveles completados juntos.`,
          `Each player controls a unique character · ${completed} levels cleared together.`
        )
      : T(
          "Cada jugador usa un personaje único. Progreso guardado por chat.",
          "Each player controls a unique character. Progress saved per chat."
        );

  const fireLockedByPeer = state.partnerOnline && state.myRole !== "fire";
  const waterLockedByPeer = state.partnerOnline && state.myRole !== "water";

  $("pick-fire").classList.toggle("selected", state.myRole === "fire");
  $("pick-water").classList.toggle("selected", state.myRole === "water");
  $("pick-fire").classList.toggle("locked-other", fireLockedByPeer);
  $("pick-water").classList.toggle("locked-other", waterLockedByPeer);
  $("lock-fire").classList.toggle("hidden", !fireLockedByPeer);
  $("lock-water").classList.toggle("hidden", !waterLockedByPeer);

  $("owner-fire").textContent =
    state.myRole === "fire" ? `${myFirst} (${T("tú", "you")})` : state.partnerOnline ? peerFirst : T("Libre", "Free");
  $("owner-water").textContent =
    state.myRole === "water" ? `${myFirst} (${T("tú", "you")})` : state.partnerOnline ? peerFirst : T("Libre", "Free");

  const fireReady = (state.myRole === "fire" && meReady) || (peerRole === "fire" && peerReady);
  const waterReady = (state.myRole === "water" && meReady) || (peerRole === "water" && peerReady);
  $("ready-fire").classList.toggle("hidden", !fireReady);
  $("ready-water").classList.toggle("hidden", !waterReady);

  // Show mutual swap button only when partner is online
  const swapBtn = $("btn-request-swap");
  swapBtn.classList.toggle("hidden", !state.partnerOnline || !state.serverConnected);
  swapBtn.textContent = state.swapPending
    ? T(`Esperando respuesta de ${peerFirst}…`, `Waiting for ${peerFirst}…`)
    : T(`⇄ Pedir cambio con ${peerFirst}`, `⇄ Request swap with ${peerFirst}`);
  swapBtn.disabled = state.swapPending;

  const lDot = $("lobby-partner-dot");
  lDot.classList.toggle("online", state.partnerOnline);
  lDot.classList.toggle("offline", !state.partnerOnline);
  if (!state.partnerOnline) {
    $("lobby-partner-text").textContent = T(
      `Esperando a ${peerFirst} en este chat…`,
      `Waiting for ${peerFirst} in this chat…`
    );
  } else if (peerReady) {
    $("lobby-partner-text").textContent = T(
      `${peerFirst} está listo — ¡pulsa Listo!`,
      `${peerFirst} is ready — tap Ready!`
    );
  } else {
    $("lobby-partner-text").textContent = T(`${peerFirst} conectado`, `${peerFirst} connected`);
  }

  const readyBtn = $("btn-ready");
  readyBtn.classList.toggle("ready-on", meReady);
  if (!state.serverConnected) {
    readyBtn.textContent = T("Jugar sin servidor", "Play offline");
  } else if (!state.partnerOnline) {
    readyBtn.textContent = meReady ? T("✓ Listo (esperando…)", "✓ Ready (waiting…)") : T("¡Estoy listo!", "I'm ready!");
  } else {
    readyBtn.textContent = meReady
      ? T(`✓ Listo — esperando a ${peerFirst}`, `✓ Ready — waiting for ${peerFirst}`)
      : T("¡Estoy listo!", "I'm ready!");
  }

  $("btn-invite").classList.toggle("hidden", state.partnerOnline && state.serverConnected);
  $("btn-practice").textContent = state.partnerOnline
    ? T("Ver el mapa del nivel", "Preview level map")
    : T("Explorar nivel mientras llega", "Explore level while waiting");

  updateMiniStatus();
  const showLobby = isLobbyVisible();
  elOverlayLobby.classList.toggle("hidden", !showLobby);
  if (showLobby) {
    elQuickChatPanel.classList.add("hidden");
    controls.reset();
  }
  updateSwapBanner();
  requestTick();
}

function loadLevel(levelNum, serverState = null) {
  const lv = state.levels.find((l) => l.n === levelNum) || state.levels[0];
  if (!lv) return;
  state.levelNum = lv.n;
  if (Number.isInteger(serverState?.attemptId)) state.lastAttemptId = serverState.attemptId;
  clearTimeout(respawnTimer);
  elQuickChatPanel.classList.add("hidden");
  state.world = createWorld(lv);
  state.completedSent = false;
  state.retryCompletionAt = 0;
  state.nextAllowedAt = 0;
  state.remoteTarget = null;
  state.lastRemoteSeq = -1;
  state.lastSentX = state.lastSentY = NaN;
  state.movableTargets.clear();
  state.movingMovables.clear();
  state.lastObjectSync = -Infinity;
  state.lastActivityAt = performance.now();
  controls.reset();
  if (serverState) {
    applyRoomState(serverState);
  }
  persistProgress();
  renderer.resetCamera(state.world);
  renderer.resize(state.world);
  if (!cameraInitialized) {
    cameraInitialized = true;
    if (renderer.view.isLandscape && renderer.view.vw >= 680) {
      renderer.cam.zoom = renderer.setZoom(1.4);
      updateZoomUi(renderer.getZoom());
    }
  }
  state.needsStaticFrame = true;
  $("overlay-victory").classList.add("hidden");
  updateHud();
}

function applyRoomState(rs) {
  const w = state.world;
  if (!w || !rs) return;
  // A reconnect snapshot supersedes local predictions, including switches
  // touched offline that never reached the room.
  if (rs.levers) {
    for (const lev of w.levers) lev.active = Boolean(rs.levers[lev.id]);
  }
  for (const pl of w.plates) {
    pl.remoteActive = Boolean(rs.plates?.[pl.id]);
    pl.active = Boolean(pl.localActive || pl.remoteActive);
  }
  if (Array.isArray(rs.collectedDiamonds)) {
    const collected = new Set(rs.collectedDiamonds.map(Number));
    w.fireCount = w.waterCount = 0;
    for (const dm of w.diamonds) {
      dm.collected = collected.has(dm.id);
      if (!dm.collected) continue;
      if (dm.t === "fire") w.fireCount++;
      else w.waterCount++;
    }
  }
  if (rs.movables && typeof rs.movables === "object") {
    for (const [id, pos] of Object.entries(rs.movables)) {
      const m = w.movables.find((x) => x.id === Number(id));
      if (m && pos && Number.isFinite(pos.x) && Number.isFinite(pos.y)) {
        m.x = pos.x;
        m.y = pos.y;
        m.vx = 0;
        m.vy = 0;
      }
    }
  }
}

function renderQuickChatGrid() {
  const grid = $("quick-chat-grid");
  // Build on first use only. Legacy rooms reject unknown IDs.
  const extended = !state.partnerOnline || !state.serverConnected || state.extendedChat;
  if (grid.dataset.extended === String(extended)) return;
  grid.dataset.extended = String(extended);
  grid.replaceChildren();
  for (const preset of QUICK_CHAT_PRESETS) {
    if (preset.v2 && !extended) continue;
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "qc-item";
    btn.dataset.preset = preset.id;
    btn.textContent = `${preset.emoji} ${preset.text}`;
    btn.addEventListener("click", () => {
      if (preset.v2 && state.serverConnected && state.partnerOnline && !state.extendedChat) {
        renderQuickChatGrid();
        return;
      }
      const now = performance.now();
      if (now - state.lastQcSent < 600) {
        showToast("Espera un momento…", 1000);
        return;
      }
      state.lastQcSent = now;
      sfx.unlock();
      haptic("light");
      $("quick-chat-panel").classList.add("hidden");
      markActive();
      if (state.serverConnected && state.partnerOnline) {
        if (!net.send({ type: "quick_chat", presetId: preset.id, attemptId: state.lastAttemptId })) {
          state.lastQcSent = -Infinity;
          showToast(T("Sin conexión. Mensaje no enviado", "Offline. Message not sent"));
        }
      } else {
        // Practice feedback stays on this device.
        showToast(T("Solo tú puedes verlo", "Only visible to you"), 1000);
        renderer.showBubble(state.myRole, preset.emoji, preset.text, 2800);
        sfx.chatPop();
      }
    });
    grid.appendChild(btn);
  }
}

function renderLevelsGrid() {
  const grid = $("levels-grid");
  grid.innerHTML = "";
  const unlocked = state.progress.unlockedLevel || 1;
  $("levels-subtitle").textContent = `${Math.min(unlocked, state.levels.length)}/${state.levels.length} desbloqueados con ${state.partnerName}`;

  for (const lv of state.levels) {
    const rec = state.progress.levels?.[String(lv.n)];
    const btn = document.createElement("button");
    btn.type = "button";
    const isLocked = lv.n > unlocked;
    btn.className = "lv-tile";
    if (rec?.completed) btn.classList.add("done");
    if (lv.n === state.levelNum) btn.classList.add("current");
    if (isLocked) btn.classList.add("locked");

    const numEl = document.createElement("span");
    numEl.textContent = String(lv.n);
    btn.appendChild(numEl);

    if (rec?.completed) {
      const sub = document.createElement("small");
      sub.textContent = formatTime(rec.bestTimeMs);
      btn.appendChild(sub);
    } else if (isLocked) {
      const sub = document.createElement("small");
      sub.textContent = "🔒";
      btn.appendChild(sub);
    }

    btn.addEventListener("click", () => {
      if (isLocked) return;
      haptic("light");
      $("overlay-levels").classList.add("hidden");
      if (state.serverConnected) {
        net.send({ type: "select_level", level: lv.n });
      } else {
        loadLevel(lv.n);
      }
    });
    grid.appendChild(btn);
  }
}

function formatTime(ms) {
  if (!Number.isFinite(ms) || ms <= 0) return "--:--";
  const totalSec = Math.floor(ms / 1000);
  const m = Math.floor(totalSec / 60);
  const s = totalSec % 60;
  return `${m}:${String(s).padStart(2, "0")}`;
}

function showVictory(level, timeMs, fireCount, waterCount, nextLevel) {
  sfx.victory();
  haptic("heavy");
  controls.reset();
  const w = state.world;
  if (w) {
    renderer.spawnBurst(w.gates.fire[0], w.gates.fire[1], "#ff6b35", 18, 5.2);
    renderer.spawnBurst(w.gates.water[0], w.gates.water[1], "#2cb5ff", 18, 5.2);
  }
  $("victory-title").textContent = `¡Nivel ${level} completado!`;
  const totalG = w ? w.totalFireDiamonds + w.totalWaterDiamonds : 0;
  $("victory-stats").textContent = `Tiempo: ${formatTime(timeMs)} · Diamantes: ${fireCount + waterCount}/${totalG}`;
  $("btn-next-level").dataset.next = String(nextLevel);
  $("btn-next-level").textContent =
    level >= state.levels.length ? "Volver al Nivel 1" : `Ir al Nivel ${nextLevel}`;
  $("overlay-victory").classList.remove("hidden");
  updateMiniStatus();
  $("overlay-lobby").classList.add("hidden");
  $("quick-chat-panel").classList.add("hidden");
}

function sendPlayerState(me, now) {
  state.seq++;
  state.lastNetSend = now;
  state.lastDirSent = me.dir;
  state.lastGroundSent = me.onGround;
  state.lastGateSent = me.atGate;
  state.lastMoving = Math.abs(me.vx) > .05;
  state.lastSentX = Math.round(me.x * 100);
  state.lastSentY = Math.round(me.y * 100);
  net.send({
    type: "player_state",
    seq: state.seq,
    attemptId: state.lastAttemptId,
    role: state.myRole,
    x: Number(me.x.toFixed(3)),
    y: Number(me.y.toFixed(3)),
    vx: Number(me.vx.toFixed(2)),
    vy: Number(me.vy.toFixed(2)),
    dir: me.dir,
    onGround: me.onGround,
    atGate: me.atGate,
  });
}

function clearPeerMotion() {
  state.movableTargets.clear();
  state.remoteTarget = null;
  state.lastSentX = NaN;
  const peer = state.world?.players[state.myRole === "fire" ? "water" : "fire"];
  if (peer) {
    peer.atGate = false;
    peer.vx = peer.vy = 0;
  }
  for (const pl of state.world?.plates || []) {
    pl.remoteActive = false;
    pl.active = Boolean(pl.localActive);
  }
  renderer.bubbles[state.myRole === "fire" ? "water" : "fire"] = null;
  state.needsStaticFrame = true;
}

const net = new GameNetClient(ctx, {
  onConnectionChange(online) {
    state.serverConnected = online;
    if (online) {
      showToast("Conectado a la sala del chat");
    } else {
      state.partnerOnline = false;
      state.rttMs = null;
      clearPeerMotion();
      state.swapPending = false;
      state.pendingSwapFrom = null;
    }
    updateHud();
  },
  onReplaced() {
    showToast("La partida se abrió en otra sesión", 4000);
  },
  onPing(ms) {
    state.rttMs = ms;
    updatePingUi();
  },
  onMessage(msg) {
    if (closed || !msg || typeof msg.type !== "string") return;
    if (loopPaused && msg.type === "quick_chat") return;
    if (msg.type === "movable_state" || msg.type === "player_state") {
      if (!Number.isFinite(msg.x) || !Number.isFinite(msg.y) ||
          !Number.isFinite(msg.vx) || !Number.isFinite(msg.vy)) return;
    }
    if ((msg.type === "quick_chat" || msg.type === "movable_state" ||
         msg.type === "plate_updated" || msg.type === "lever_updated" || msg.type === "diamond_collected") &&
        msg.attemptId != null && msg.attemptId !== state.lastAttemptId) return;
    switch (msg.type) {
      case "welcome": {
        state.extendedChat = msg.quickChatVersion >= 2;
        const sameActiveAttempt =
          state.myRole === msg.you.role && !state.world?.players[state.myRole]?.dead &&
          state.phase === "playing" &&
          msg.room.phase === "playing" &&
          state.world &&
          state.levelNum === msg.room.level &&
          state.lastAttemptId === msg.room.state?.attemptId;
        state.progress = msg.progress;
        state.myRole = msg.you.role;
        state.phase = msg.room.phase || "lobby";
        state.readyIds = new Set(msg.room.ready || []);
        state.partnerOnline = Boolean(msg.partner.online);
        if (msg.partner.name) state.partnerName = msg.partner.name;
        state.swapPending = false;
        state.pendingSwapFrom = null;
        state.lastRemoteSeq = -1;
        state.movableTargets.clear();
        state.lastSentX = NaN;
        state.remoteTarget = null;
        if (sameActiveAttempt) {
          // Seamless reconnect mid-level (4G <-> Wi-Fi handoff) without snapping back to spawn!
          applyRoomState(msg.room.state);
          for (const pl of state.world.plates) {
            if (pl.localActive) net.send({type: "plate_state", attemptId: state.lastAttemptId, id: pl.id, active: true});
          }
          showToast("Reconectado a la partida");
        } else {
          loadLevel(msg.room.level, msg.room.state);
        }
        if (state.phase === "lobby") state.practicingWhileWaiting = false;
        if (state.phase === "playing" && msg.room.state?.completed && elOverlayVictory.classList.contains("hidden")) {
          const rs = msg.room.state;
          state.completedSent = true;
          showVictory(
            state.levelNum,
            rs.completionMs ?? state.world.elapsedMs,
            rs.fireCount,
            rs.waterCount,
            state.levelNum >= state.levels.length ? 1 : state.levelNum + 1
          );
        }
        updateHud();
        break;
      }
      case "partner_status": {
        state.partnerOnline = Boolean(msg.online);
        clearPeerMotion();
        if (msg.name) state.partnerName = msg.name;
        if (Array.isArray(msg.ready)) state.readyIds = new Set(msg.ready);
        if (msg.phase) state.phase = msg.phase;
        if (state.partnerOnline) {
          // Reset remote sequence tracker so a restarted partner (seq=1) is never dropped!
          state.lastRemoteSeq = -1;
          showToast(`${state.partnerName} entró al juego`);
          if (state.phase === "lobby") state.practicingWhileWaiting = false;
        } else {
          state.swapPending = false;
          state.pendingSwapFrom = null;
          showToast(`${state.partnerName} salió del juego`);
        }
        updateHud();
        break;
      }
      case "lobby_state": {
        state.phase = msg.phase || "lobby";
        state.readyIds = new Set(msg.ready || []);
        state.swapPending = false;
        state.pendingSwapFrom = null;
        if (msg.roles) {
          state.progress.roles = msg.roles;
          persistProgress();
          const nextRole = msg.roles[ctx.myUserId] || state.myRole;
          if (nextRole !== state.myRole) {
            controls.reset();
            clearPeerMotion();
            state.myRole = nextRole;
            renderer.resetCamera(state.world);
            if (msg.swapped) {
              showToast(`¡Cambio aceptado! Ahora eres ${nextRole === "fire" ? "Fuego" : "Agua"}`);
            }
          }
        }
        if (msg.swapped && msg.state) loadLevel(msg.level, msg.state);
        else updateHud();
        break;
      }
      case "swap_pending": {
        state.swapPending = true;
        showToast(`Solicitud enviada a ${msg.toName || state.partnerName}`);
        updateHud();
        break;
      }
      case "swap_requested": {
        state.pendingSwapFrom = {
          fromUserId: msg.fromUserId,
          fromName: msg.fromName || state.partnerName,
          wantRole: msg.wantRole,
        };
        sfx.chatPop();
        haptic("medium");
        updateSwapBanner();
        break;
      }
      case "swap_declined": {
        state.swapPending = false;
        showToast(`${msg.byName || state.partnerName} prefirió mantener su personaje`);
        updateHud();
        break;
      }
      case "match_started": {
        state.phase = "playing";
        state.practicingWhileWaiting = false;
        state.readyIds.clear();
        state.swapPending = false;
        state.pendingSwapFrom = null;
        if (msg.roles) {
          state.progress.roles = msg.roles;
          state.myRole = msg.roles[ctx.myUserId] || state.myRole;
        }
        haptic("heavy");
        showToast("¡A jugar!");
        loadLevel(msg.level, msg.state);
        break;
      }
      case "roles_updated": {
        state.progress.roles = msg.roles;
        persistProgress();
        state.myRole = msg.roles[ctx.myUserId] || state.myRole;
        state.readyIds = new Set(msg.ready || []);
        loadLevel(msg.level || state.levelNum, msg.state);
        showToast(state.myRole === "fire" ? "Ahora eres Fuego" : "Ahora eres Agua");
        break;
      }
      case "level_loaded": {
        if (msg.phase) state.phase = msg.phase;
        if (Array.isArray(msg.ready)) state.readyIds = new Set(msg.ready);
        loadLevel(msg.level, msg.state);
        break;
      }
      case "quick_chat": {
        markActive();
        const preset = QUICK_CHAT_PRESETS.find(p => p.id === msg.presetId);
        renderer.showBubble(msg.role, preset?.emoji ?? msg.emoji, preset?.text ?? msg.text, 2800);
        sfx.chatPop();
        if (msg.userId !== ctx.myUserId) {
          haptic("light");
        }
        break;
      }
      case "player_state": {
        if (msg.attemptId != null && msg.attemptId !== state.lastAttemptId) return;
        const seq = Number.isInteger(msg.seq) ? msg.seq : 0;
        if (seq > 0 && seq <= state.lastRemoteSeq) return;
        if (seq > 0) state.lastRemoteSeq = seq;
        const role = msg.role === "water" ? "water" : "fire";
        if (role !== state.myRole && state.world) {
          // Stationary heartbeats keep the connection alive, not the GPU.
          const peer = state.world.players[role];
          if (Math.abs(msg.x - peer.x) > .015 || Math.abs(msg.y - peer.y) > .015 ||
              Math.abs(msg.vx) > .05 || Math.abs(msg.vy) > .05 || msg.dir !== peer.dir ||
              msg.atGate !== peer.atGate) markActive();
          state.remoteTarget = {
            role,
            x: msg.x,
            y: msg.y,
            vx: msg.vx,
            vy: msg.vy,
            dir: msg.dir,
            onGround: msg.onGround,
            atGate: msg.atGate,
            at: performance.now(),
          };
        }
        break;
      }
      case "movable_state": {
        const body = state.world?.movables.find(m => m.id === msg.id);
        if (!body) break;
        // Repeated rest packets should not wake the renderer. Keep the final stop
        // packet for reconciliation when a previously moving object settles.
        if (Math.abs(body.x - msg.x) > .015 || Math.abs(body.y - msg.y) > .015 ||
            Math.abs(msg.vx) > .05 || Math.abs(msg.vy) > .05) markActive();
        // Receiving authority for this body cancels any outstanding local stop.
        state.movingMovables.delete(msg.id);
        state.movableTargets.set(msg.id, {
          x: msg.x,
          y: msg.y,
          vx: msg.vx,
          vy: msg.vy,
          at: performance.now(),
        });
        break;
      }
      case "lever_updated": {
        if (!state.world) break;
        const lev = state.world.levers.find((l) => l.id === msg.id);
        if (lev && lev.active !== msg.active) {
          lev.active = msg.active;
          sfx.lever();
        }
        break;
      }
      case "plate_updated": {
        if (!state.world) break;
        if (msg.by && msg.by === ctx.myUserId) break;
        const pl = state.world.plates.find((p) => p.id === msg.id);
        if (pl) {
          const prevActive = pl.active;
          pl.remoteActive = Boolean(msg.active);
          pl.active = Boolean(pl.localActive || pl.remoteActive);
          if (pl.active !== prevActive) {
            sfx.plate();
          }
        }
        break;
      }
      case "diamond_collected": {
        if (!state.world) break;
        const dm = state.world.diamonds.find((d) => d.id === msg.id);
        if (dm && !dm.collected) {
          dm.collected = true;
          renderer.spawnBurst(dm.x, dm.y, dm.t === "fire" ? "#ff9233" : "#38bdf8", 12);
          sfx.diamond(dm.t);
        }
        state.world.fireCount = msg.fireCount;
        state.world.waterCount = msg.waterCount;
        updateHud();
        break;
      }
      case "level_reset": {
        if (Number.isInteger(msg.attemptId)) state.lastAttemptId = msg.attemptId;
        if (msg.reason !== "manual") {
          if (!state.world?.players[state.myRole]?.dead) {
            sfx.death();
            haptic("heavy");
          }
          showToast("¡Reiniciando nivel!");
        }
        loadLevel(state.levelNum);
        break;
      }
      case "level_completed": {
        if (msg.level !== state.levelNum || (msg.attemptId != null && msg.attemptId !== state.lastAttemptId)) return;
        if (state.completedSent) return;
        state.completedSent = true;
        state.progress = msg.progress;
        persistProgress();
        showVictory(msg.level, msg.timeMs, msg.fireCount, msg.waterCount, msg.nextLevel);
        break;
      }
      case "error": {
        showToast(msg.message || "Error de sincronización", 2600);
        break;
      }
    }
  },
});

function updateMiniStatus() {
  const status = $("mini-status");
  const done = !elOverlayVictory.classList.contains("hidden");
  const label = done ? T("Nivel superado", "Level complete")
    : !state.serverConnected ? T("Sin conexión", "Offline")
    : !state.partnerOnline ? T("Esperando", "Waiting")
    : state.phase === "lobby" ? T("Sala", "Lobby") : "";
  status.textContent = label;
  status.hidden = !label;
}

const miniButton = $("btn-mini");
if (window.LagramFwBridge?.minimizeGame) {
  const lobbyMini = $("btn-lobby-mini");
  lobbyMini.textContent = T("Minimizar", "Minimize");
  lobbyMini.classList.remove("hidden");
  lobbyMini.addEventListener("click", () => miniButton.click());
  miniButton.classList.remove("hidden");
  miniButton.addEventListener("click", () => {
    if (!closed && !minimized) window.LagramFwBridge.minimizeGame();
  });
}

// Wire UI buttons
$("btn-back").addEventListener("click", () => {
  haptic("light");
  window.__fwBeforeClose();
  closeGame();
});

$("btn-levels").addEventListener("click", () => {
  haptic("light");
  controls.reset();
  $("quick-chat-panel").classList.add("hidden");
  renderLevelsGrid();
  $("overlay-levels").classList.remove("hidden");
  $("overlay-lobby").classList.add("hidden");
});

$("btn-lobby-level").addEventListener("click", () => {
  haptic("light");
  renderLevelsGrid();
  $("overlay-levels").classList.remove("hidden");
  $("overlay-lobby").classList.add("hidden");
});

$("btn-levels-close").addEventListener("click", () => {
  $("overlay-levels").classList.add("hidden");
  updateHud();
});

$("btn-lobby").addEventListener("click", () => {
  haptic("light");
  controls.reset();
  $("quick-chat-panel").classList.add("hidden");
  state.practicingWhileWaiting = false;
  if (state.serverConnected) {
    net.send({ type: "open_lobby" });
  } else {
    state.phase = "lobby";
    updateHud();
  }
});

// Exclusive role selection
function handlePickRole(desired) {
  sfx.unlock();
  if (state.myRole === desired) {
    return;
  }
  if (state.partnerOnline && state.serverConnected) {
    haptic("light");
    showToast(`Ya está ocupado por ${state.partnerName}. Usa "Pedir cambio".`);
    return;
  }
  haptic("medium");
  if (state.serverConnected) {
    net.send({ type: "select_role", role: desired });
  } else {
    controls.reset();
    const previous = state.world?.players[state.myRole];
    if (previous) {
      previous.vx = previous.vy = previous.jumpBuf = 0;
      previous.blinking = false;
    }
    state.myRole = desired;
    renderer.resetCamera(state.world);
    state.needsStaticFrame = true;
    markActive();
    updateHud();
  }
}

$("pick-fire").addEventListener("click", () => handlePickRole("fire"));
$("pick-water").addEventListener("click", () => handlePickRole("water"));
$("role-badge").addEventListener("click", () => {
  if (!state.partnerOnline) {
    handlePickRole(state.myRole === "fire" ? "water" : "fire");
  }
});

$("btn-request-swap").addEventListener("click", () => {
  sfx.unlock();
  haptic("medium");
  if (state.serverConnected && state.partnerOnline) {
    net.send({ type: "swap_request" });
  }
});

$("btn-swap-accept").addEventListener("click", () => {
  haptic("medium");
  state.pendingSwapFrom = null;
  updateSwapBanner();
  net.send({ type: "swap_response", accept: true });
});

$("btn-swap-decline").addEventListener("click", () => {
  haptic("light");
  state.pendingSwapFrom = null;
  updateSwapBanner();
  net.send({ type: "swap_response", accept: false });
});

$("btn-quick-chat").addEventListener("click", () => {
  sfx.unlock();
  haptic("light");
  const panel = $("quick-chat-panel");
  const willOpen = panel.classList.contains("hidden");
  panel.classList.toggle("hidden", !willOpen);
  if (willOpen) {
    renderQuickChatGrid();
    controls.reset();
    const me = state.world?.players[state.myRole];
    panel.classList.toggle("dock-left", !!me && me.x > renderer.cam.x);
    panel.scrollTop = 0;
  }
});

$("btn-qc-close").addEventListener("click", () => {
  $("quick-chat-panel").classList.add("hidden");
});

$("btn-ready").addEventListener("click", () => {
  sfx.unlock();
  haptic("heavy");
  if (!state.serverConnected) {
    state.phase = "playing";
    state.practicingWhileWaiting = false;
    updateHud();
    return;
  }
  const want = !state.readyIds.has(ctx.myUserId);
  net.send({ type: "set_ready", ready: want });
});

$("btn-restart").addEventListener("click", () => {
  haptic("light");
  controls.reset();
  if (state.serverConnected) {
    net.send({ type: "restart_level", attemptId: state.lastAttemptId });
  } else {
    loadLevel(state.levelNum);
  }
});

$("btn-sound").addEventListener("click", () => {
  sfx.setEnabled(!sfx.enabled);
  if (sfx.enabled) sfx.unlock();
  saveLocalCache("muted", !sfx.enabled);
  updateSoundIcon();
});

$("btn-invite").addEventListener("click", () => {
  haptic("medium");
  const ok = sendInviteToChat(state.levelNum);
  showToast(ok ? "Invitación enviada al chat" : "Abre la 2.ª pestaña con el mismo par para jugar");
  state.practicingWhileWaiting = true;
  updateHud();
});

$("btn-practice").addEventListener("click", () => {
  haptic("light");
  state.practicingWhileWaiting = true;
  updateHud();
});

$("btn-next-level").addEventListener("click", () => {
  haptic("medium");
  const nextLv = Number($("btn-next-level").dataset.next || state.levelNum + 1);
  const clamped = nextLv > state.levels.length ? 1 : nextLv;
  if (elOverlayVictory.classList.contains("hidden")) return;
  if (state.serverConnected) {
    const now = performance.now();
    if (now < state.nextAllowedAt) return;
    if (net.send({ type: "select_level", level: clamped, attemptId: state.lastAttemptId })) {
      state.nextAllowedAt = now + Math.max(1000, 3 * state.rttMs);
    }
  } else {
    showToast("Esperando reconexión…");
  }
});

$("btn-replay-level").addEventListener("click", () => {
  if (elOverlayVictory.classList.contains("hidden")) return;
  haptic("light");
  if (state.serverConnected) {
    net.send({ type: "restart_level", attemptId: state.lastAttemptId });
  } else {
    showToast("Esperando reconexión…");
  }
});

function updateZoomUi(zoomVal) {
  markActive();
  const label = zoomVal <= 1.04 ? "1×" : `${zoomVal.toFixed(1)}×`;
  const zEl = $("zoom-label");
  if (zEl && zEl.textContent !== label) zEl.textContent = label;
  return label;
}

function handleZoomCycle() {
  haptic("light");
  const zoom = renderer.cycleZoomMode();
  const label = updateZoomUi(zoom);
  showToast(zoom <= 1.04 ? "Cámara: Vista completa" : `Cámara: Zoom ${label}`, 1200);
}

$("btn-zoom").addEventListener("click", handleZoomCycle);
$("btn-zoom-pad")?.addEventListener("click", handleZoomCycle);

$("btn-rotate").addEventListener("click", () => {
  haptic("light");
  const ok = toggleOrientation();
  if (!ok) {
    showToast("Gira tu teléfono para cambiar entre vertical y horizontal", 1800);
  }
});

// Zero-conflict canvas pinch-to-zoom & pan (ONLY reacts on #game-canvas, never on controls!)
const canvasEl = $("game-canvas");
canvasEl.addEventListener("contextrestored", () => {
  renderer.invalidBackdrop = true;
  renderer.terrainCache = null;
  state.needsStaticFrame = true;
  requestTick();
});
const canvasPtrs = new Map();
let lastPinchDist = null;
let lastPanMid = null;

function getPinchMetrics() {
  const pts = Array.from(canvasPtrs.values());
  if (pts.length < 2) return null;
  const dx = pts[1].x - pts[0].x;
  const dy = pts[1].y - pts[0].y;
  return {
    dist: Math.hypot(dx, dy),
    midX: (pts[0].x + pts[1].x) * 0.5,
    midY: (pts[0].y + pts[1].y) * 0.5,
  };
}

canvasEl.addEventListener("pointerdown", (e) => {
  if (isOverlayBlocking()) return;
  if (canvasEl.hasPointerCapture && e.isTrusted) canvasEl.setPointerCapture(e.pointerId);
  canvasPtrs.set(e.pointerId, { x: e.clientX, y: e.clientY });
  if (canvasPtrs.size === 2) {
    const m = getPinchMetrics();
    lastPinchDist = m ? m.dist : null;
    lastPanMid = m ? { x: m.midX, y: m.midY } : null;
  } else if (canvasPtrs.size === 1) {
    lastPanMid = { x: e.clientX, y: e.clientY };
  }
});

canvasEl.addEventListener("pointermove", (e) => {
  if (!canvasPtrs.has(e.pointerId)) return;
  canvasPtrs.set(e.pointerId, { x: e.clientX, y: e.clientY });
  if (canvasPtrs.size === 2) {
    const m = getPinchMetrics();
    if (m && lastPinchDist && lastPinchDist > 10) {
      const ratio = m.dist / lastPinchDist;
      const next = renderer.setZoom(renderer.getZoom() * ratio);
      updateZoomUi(next);
      if (lastPanMid) {
        renderer.panByScreenPixels(m.midX - lastPanMid.x, m.midY - lastPanMid.y);
      }
    }
    if (m) {
      lastPinchDist = m.dist;
      lastPanMid = { x: m.midX, y: m.midY };
    }
  } else if (canvasPtrs.size === 1 && renderer.getZoom() > 1.05 && lastPanMid) {
    markActive();
    renderer.panByScreenPixels(e.clientX - lastPanMid.x, e.clientY - lastPanMid.y);
    lastPanMid = { x: e.clientX, y: e.clientY };
  }
});

const clearCanvasPtr = (e) => {
  if (!canvasPtrs.delete(e.pointerId)) return;
  if (canvasPtrs.size < 2) lastPinchDist = null;
  // After a pinch, continue at the remaining finger, not the old midpoint.
  if (canvasPtrs.size === 1) lastPanMid = canvasPtrs.values().next().value;
  if (canvasPtrs.size === 0) lastPanMid = null;
};
canvasEl.addEventListener("pointerup", clearCanvasPtr);
canvasEl.addEventListener("pointercancel", clearCanvasPtr);
canvasEl.addEventListener("lostpointercapture", clearCanvasPtr);

// Mouse wheel zoom support for desktop browser testing
canvasEl.addEventListener("wheel", (e) => {
  e.preventDefault();
  const next = renderer.setZoom(renderer.getZoom() + (e.deltaY < 0 ? 0.2 : -0.2));
  updateZoomUi(next);
}, { passive: false });

let resizeTimer;
function handleViewportResize() {
  if (!state.world || loopPaused) return;
  // Window, visualViewport and Android insets often change in the same frame.
  resizePending = true;
  requestTick();
  clearTimeout(resizeTimer);
  resizeTimer = setTimeout(() => {
    resizePending = true;
    requestTick();
  }, 160);
}

window.addEventListener("resize", handleViewportResize);
window.addEventListener("orientationchange", handleViewportResize);
if (window.visualViewport) {
  window.visualViewport.addEventListener("resize", handleViewportResize);
}

// Native Android / background lifecycle hooks (zero background CPU, instant resume reconnect, clean close)
let rafId = 0;
let loopPaused = false;
let nativePaused = false;
window.__fwThermal = (limited, warm = limited) => {
  if (!!renderer.limited === limited && !!renderer.warm === warm) return;
  renderer.warm = warm;
  renderer.limited = limited;
  nextFrame = 0;
  handleViewportResize();
};
let closed = false;
let respawnTimer;
let cameraInitialized = false;
const levelRequest = new AbortController();
let resizePending = false;
let ticking = false;

function requestTick() {
  if (!loopPaused && !ticking && !rafId && state.world) rafId = requestAnimationFrame(tick);
}

function markActive() {
  const now = performance.now();
  if (now - state.lastActivityAt > IDLE_AFTER_MS) nextFrame = 0;
  state.lastActivityAt = now;
  requestTick();
}

function stopLoop() {
  loopPaused = true;
  lastFrame = null;
  nextFrame = lastDraw = acc = 0;
  clearTimeout(resizeTimer);
  if (rafId) {
    cancelAnimationFrame(rafId);
    rafId = 0;
  }
}

function syncLifecycle() {
  if (closed) return;
  if (nativePaused || document.hidden) {
    if (loopPaused) return;
    // Publish one neutral sample before Android suspends timers mid-stride.
    if (state.serverConnected && state.world && state.phase === "playing") {
      const me = state.world.players[state.myRole];
      if (me.vx || me.vy) sendPlayerState({...me, vx: 0, vy: 0}, performance.now());
    }
    stopLoop();
    net.pause();
    sfx.suspend();
    controls.reset();
    canvasPtrs.clear();
    lastPinchDist = lastPanMid = null;
  } else if (loopPaused) {
    loopPaused = false;
    if (state.world) {
      state.lastSentX = NaN;
      state.lastNetSend = -Infinity;
      handleViewportResize();
      net.resume();
      markActive();
    }
    if (!minimized) sfx.resume();
  }
}
let previousCamera;
window.__fwMini = (active) => {
  if (closed || minimized === active) return;
  minimized = active;
  document.documentElement.classList.toggle("mini", active);
  controls.reset();
  canvasPtrs.clear();
  lastPanMid = lastPinchDist = null;
  renderer.mini = active;
  if (active) {
    previousCamera = {...renderer.cam};
    renderer.cam.zoom = renderer.setZoom(1, true);
    sfx.suspend();
    elQuickChatPanel.classList.add("hidden");
    elOverlayLevels.classList.add("hidden");
    updateMiniStatus();
  } else {
    Object.assign(renderer.cam, previousCamera);
    renderer.snapCamera = true;
    if (!loopPaused) sfx.resume();
  }
  state.needsStaticFrame = true;
  handleViewportResize();
  markActive();
};
window.__fwOnPause = () => { nativePaused = true; syncLifecycle(); };
window.__fwOnResume = () => { nativePaused = false; syncLifecycle(); };
window.__fwAudioFocus = (hasFocus) => {
  sfx.setFocus(Boolean(hasFocus));
};
window.__fwBeforeClose = () => {
  if (closed) return;
  closed = true;
  stopLoop();
  levelRequest.abort();
  clearTimeout(respawnTimer);
  clearTimeout(state.toastTimer);
  sfx.dispose();
  controls.reset();
  controls.destroy();
  canvasPtrs.clear();
  renderer.terrainCache = null;
  net.dispose();
};
window.__fwHandleBack = () => {
  if (!elOverlayLevels.classList.contains("hidden")) {
    elOverlayLevels.classList.add("hidden");
    updateHud();
    return true;
  }
  if (!elQuickChatPanel.classList.contains("hidden")) {
    elQuickChatPanel.classList.add("hidden");
    return true;
  }
  return false;
};
document.addEventListener("visibilitychange", syncLifecycle);
window.addEventListener("pagehide", () => {
  window.__fwBeforeClose();
});

const physicsEvents = {
  onPush(id) {
    state.movableTargets.delete(id);
  },
  onJump(p) {
    sfx.jump(p.role);
    renderer.spawnBurst(p.x, p.y + p.h * 0.45, "#e2e8f0", 5, 2.1);
    if (state.serverConnected) {
      sendPlayerState(p, performance.now());
    }
  },
  onLever(id, active) {
    sfx.lever();
    haptic("medium");
    if (state.serverConnected) {
      net.send({ type: "toggle_lever", attemptId: state.lastAttemptId, id, active });
    }
  },
  onPlate(id, active) {
    sfx.plate();
    if (state.serverConnected) {
      net.send({ type: "plate_state", attemptId: state.lastAttemptId, id, active });
    }
  },
  onDiamond(d) {
    sfx.diamond(d.t);
    haptic("light");
    renderer.spawnBurst(d.x, d.y, d.t === "fire" ? "#ff9233" : "#38bdf8", 12);
    updateHud();
    if (state.serverConnected) {
      net.send({ type: "collect_diamond", attemptId: state.lastAttemptId, id: d.id, diamondType: d.t });
    }
  },
  onDeath(p, reason) {
    sfx.death();
    haptic("heavy");
    controls.reset();
    // The renderer emits one burst on the live-to-dead transition.
    if (state.serverConnected) {
      net.send({ type: "player_died", attemptId: state.lastAttemptId, reason });
    } else {
      const attempt = state.world;
      respawnTimer = setTimeout(() => {
        if (!closed && state.world === attempt && !state.serverConnected) loadLevel(state.levelNum);
      }, 550);
    }
  },
};

// Carry fractional deadlines across refreshes (90 Hz used to lock at 45 fps).
const FIXED_DT = 1 / 60;
const IDLE_AFTER_MS = 1000;
let lastFrame = null;
let nextFrame = 0;
let lastDraw = 0;
let acc = 0;

function tick(now) {
  rafId = 0;
  if (loopPaused) return;
  ticking = true;
  const again = advanceFrame(now);
  ticking = false;
  if (again) requestTick();
  else {
    lastFrame = null;
    nextFrame = lastDraw = acc = 0;
  }
}

function advanceFrame(now) {
  if (resizePending) {
    resizePending = false;
    if (renderer.resize(state.world)) state.needsStaticFrame = true;
  }
  const idle = now - state.lastActivityAt > IDLE_AFTER_MS;
  const interval = 1000 / (idle || minimized || renderer.limited ? 30 : 60);
  if (!state.needsStaticFrame && now + .5 < nextFrame) return true;
  nextFrame = (Math.abs(nextFrame - now) < interval ? nextFrame : now) + interval;
  const frameDt = lastFrame === null ? FIXED_DT : Math.min(.05, Math.max(0, (now - lastFrame) / 1000));
  lastFrame = now;
  const w = state.world;
  if (w) {
    const paused =
      !elOverlayVictory.classList.contains("hidden") ||
      !elOverlayLevels.classList.contains("hidden") ||
      isLobbyVisible();

    if (paused) {
      acc = 0;
      if (state.needsStaticFrame) {
        state.needsStaticFrame = false;

        renderer.render(w, now / 1000, FIXED_DT, {
          myRole: state.myRole,
          myName: ctx.myName,
          peerName: state.partnerName,
          partnerOnline: state.partnerOnline,
        });
      }
      return false; // HUD changes or a resize wake the static scene.
    }

    acc += frameDt;

    while (acc + 1e-9 >= FIXED_DT) {
      acc -= FIXED_DT;
      {
        w.elapsedMs += FIXED_DT * 1000;
        const inp = controls.getInput();
        if (inp.left || inp.right || inp.jumpHeld || inp.jumpPressed) {
          state.lastActivityAt = now;
        }
        stepDoors(w, FIXED_DT, state.myRole);
        stepMovables(w, FIXED_DT);
        stepLocalPlayer(w, state.myRole, inp, FIXED_DT, physicsEvents);
        stepPlates(w, physicsEvents, state.myRole);

        if (
          !state.completedSent && now >= state.retryCompletionAt && state.serverConnected &&
          state.partnerOnline &&
          state.phase === "playing" &&
          w.players.fire.atGate &&
          w.players.water.atGate
        ) {
          // WebSocket ordering guarantees our gate arrives before the victory request.
          sendPlayerState(w.players[state.myRole], now);
          net.send({ type: "level_complete", attemptId: state.lastAttemptId, timeMs: Math.round(w.elapsedMs) });
          state.retryCompletionAt = now + 600;
        }
      }
    }

    if (state.remoteTarget && !state.remoteTarget.settled) {
      const rt = state.remoteTarget;
      const rp = w.players[rt.role];
      // Adaptive dead-reckoning tuned for same-city (25ms) AND cross-country (200-300ms) RTT
      const oneWaySec = state.rttMs !== null ? Math.min(0.16, Math.max(0.02, state.rttMs / 2000)) : 0.05;
      const stale = now - rt.at > 250;
      const age = stale || rt.atGate ? 0 : Math.min(.08, oneWaySec + .025, Math.max(0, (now - rt.at) / 1000));
      const predX = rt.x + rt.vx * age;
      const predY = rt.onGround ? rt.y : rt.y + rt.vy * age * 0.55;
      const dx = predX - rp.x, dy = predY - rp.y;
      if (dx * dx + dy * dy > 3.5 * 3.5 || (Math.abs(dx) < .004 && Math.abs(dy) < .004)) {
        rp.x = predX;
        rp.y = predY;
      } else {
        // Settle quickly on stops and reversals, soften corrections on long links.
        const stopping = Math.abs(rt.vx) < .05 || rp.vx * rt.vx < 0;
        const rate = stopping ? 32 : 25 - 35 * oneWaySec;
        const k = 1 - Math.exp(-rate * frameDt);
        rp.x += (predX - rp.x) * k;
        rp.y += (predY - rp.y) * k;
      }
      rp.vx = stale ? 0 : rt.vx;
      rp.vy = stale ? 0 : rt.vy;
      rp.dir = rt.dir;
      rp.onGround = rt.onGround;
      rp.atGate = rt.atGate;
      rt.settled = stale && rp.x === rt.x && rp.y === rt.y;
      if (Math.abs(rp.vx) > 0.6) rp.anim += frameDt * 11;
    }

    if (state.movableTargets.size > 0) {
      const mk = 1 - Math.exp(-14 * frameDt);
      for (const [id, mt] of state.movableTargets.entries()) {
        if (now - mt.at > 400) {
          state.movableTargets.delete(id);
          continue;
        }
        const m = w.movables.find((x) => x.id === id);
        if (m) {
          m.x += (mt.x - m.x) * mk;
          m.y += (mt.y - m.y) * mk;
          m.vx = mt.vx;
          m.vy = mt.vy;
        }
      }
    }

    // Keep 60 FPS active while player, doors, or particles are in motion
    {
      const meNow = w.players[state.myRole];
      if (
        (meNow && (Math.abs(meNow.vx) > 0.05 || Math.abs(meNow.vy) > 0.05)) ||
        renderer.particles.length > 0 || renderer.cam.zoom !== renderer.cam.targetZoom ||
        w.movables.some(m => Math.abs(m.vx) > .05 || Math.abs(m.vy) > .05) ||
        w.doors.some((d) => Math.abs(d.dx) > 0.001 || Math.abs(d.dy) > 0.001)
      ) {
        state.lastActivityAt = now;
      }
    }

    // 20 Hz state sync (lower 4G/5G radio heat) + instant edge triggers + final rest packet for movables
    if (state.serverConnected && !paused) {
      const me = w.players[state.myRole];
      const edgeChanged =
        (Math.abs(me.vx) > .05) !== state.lastMoving ||
        me.dir !== state.lastDirSent ||
        me.onGround !== state.lastGroundSent ||
        me.atGate !== state.lastGateSent;
      const elapsed = now - state.lastNetSend;
      const due = elapsed >= 49.5;
      const moved = state.lastSentX !== Math.round(me.x * 100) ||
                    state.lastSentY !== Math.round(me.y * 100);
      // Don't queue outdated motion behind a congested link. Keep edges and game events.
      const writable = (net.ws?.bufferedAmount || 0) < 2048;
      if (writable && ((edgeChanged && elapsed >= 12) || (due && (moved || elapsed >= 900)))) {
        sendPlayerState(me, now);
      }
      // Bodies continue travelling after their player stops. Sample independently and
      // avoid echoing corrections back to the peer that currently owns the body.
      if (writable && w.movables.length && now - state.lastObjectSync >= 49.5) {
        state.lastObjectSync = now;
        for (const m of w.movables) {
          if (state.movableTargets.has(m.id)) continue;
          const moving = Math.abs(m.vx) > 0.05 || Math.abs(m.vy) > 0.05;
          if (moving) {
            state.movingMovables.add(m.id);
            net.send({
              type: "movable_state", attemptId: state.lastAttemptId,
              id: m.id,
              x: Number(m.x.toFixed(3)),
              y: Number(m.y.toFixed(3)),
              vx: Number(m.vx.toFixed(2)),
              vy: Number(m.vy.toFixed(2)),
            });
          } else if (state.movingMovables.has(m.id)) {
            state.movingMovables.delete(m.id);
            net.send({
              type: "movable_state", attemptId: state.lastAttemptId,
              id: m.id,
              x: Number(m.x.toFixed(3)),
              y: Number(m.y.toFixed(3)),
              vx: 0,
              vy: 0,
            });
          }
        }
      }
    }

    // Keep simulation and networking live. Only decorative animation needs redrawing at rest.
    const minDrawInterval = minimized ? (idle ? 249 : 66) : (idle ? 99.5 : 0);
    if (!state.needsStaticFrame && now - lastDraw < minDrawInterval) return true;
    state.needsStaticFrame = false;
    const drawDt = lastDraw ? Math.min(minimized ? .26 : .12, (now - lastDraw) / 1000) : frameDt;
    lastDraw = now;
    renderer.render(w, now / 1000, drawDt, {
      myRole: state.myRole,
      myName: ctx.myName,
      peerName: state.partnerName,
      partnerOnline: state.partnerOnline,
    });
  }

  return true;
}

async function boot() {
  updateSoundIcon();
  try {
    const resp = await fetch("./data/levels.json", { signal: levelRequest.signal });
    state.levels = await resp.json();
  } catch {
    if (closed) return;
    showToast(T("No se pudieron cargar los niveles", "Could not load levels"), 4000);
    return;
  }

  const startLv =
    ctx.requestedLevel && ctx.requestedLevel <= (state.progress.unlockedLevel || 1)
      ? ctx.requestedLevel
      : state.progress.lastLevel || state.progress.unlockedLevel || 1;
  if (closed) return;
  syncLifecycle();
  loadLevel(startLv);
  if (!loopPaused && !net.ws) net.resume();
  requestTick();
}

boot();
