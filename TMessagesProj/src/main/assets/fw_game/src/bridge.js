/**
 * Bridge wrapper connecting the game to LaGram's native BaseFragment
 * (window.LagramFwBridge) with a clean URL-query fallback for browser testing.
 */
function computePairId(a, b) {
  const na = Number(a);
  const nb = Number(b);
  if (!Number.isFinite(na) || !Number.isFinite(nb) || na === nb) return "fw_1001_2002";
  return `fw_${Math.min(na, nb)}_${Math.max(na, nb)}`;
}

export function getBridgeContext() {
  const native = window.LagramFwBridge;
  if (native && typeof native.getContextInfo === "function") {
    try {
      const info = JSON.parse(native.getContextInfo());
      const pairId = info.pairId || computePairId(info.myUserId, info.peerUserId);
      const rawLang = String(info.lang || navigator.language || "es").toLowerCase();
      return {
        isNative: true,
        myUserId: String(info.myUserId),
        myName: String(info.myName || (rawLang.startsWith("en") ? "You" : "Tú")),
        peerUserId: String(info.peerUserId),
        peerName: String(info.peerName || (rawLang.startsWith("en") ? "Contact" : "Contacto")),
        pairId,
        serverUrl: String(info.serverUrl || ""),
        theme: info.theme === "light" ? "light" : "dark",
        lang: rawLang.startsWith("en") ? "en" : "es",
        requestedLevel: Number.isInteger(info.requestedLevel) ? info.requestedLevel : null,
      };
    } catch {
      // fall through to URL fallback
    }
  }

  const q = new URLSearchParams(window.location.search);
  const me = q.get("me") || "1001";
  const peer = q.get("peer") || "2002";
  const wsParam = q.get("ws") || "";
  const reqLv = Number(q.get("level"));
  const rawLang = String(q.get("lang") || navigator.language || "es").toLowerCase();
  return {
    isNative: false,
    myUserId: me,
    myName: q.get("meName") || (rawLang.startsWith("en") ? "Player 1" : "Jugador 1"),
    peerUserId: peer,
    peerName: q.get("peerName") || (rawLang.startsWith("en") ? "Player 2" : "Jugador 2"),
    pairId: q.get("pair") || computePairId(me, peer),
    serverUrl: wsParam || `${window.location.protocol === "https:" ? "wss" : "ws"}://${window.location.hostname || "127.0.0.1"}:8787/ws`,
    theme: q.get("theme") === "light" ? "light" : "dark",
    lang: rawLang.startsWith("en") ? "en" : "es",
    requestedLevel: Number.isInteger(reqLv) && reqLv >= 1 ? reqLv : null,
  };
}

export function haptic(kind = "light") {
  if (document.hidden || document.documentElement.classList.contains("mini")) return;
  try {
    if (window.LagramFwBridge?.haptic) {
      window.LagramFwBridge.haptic(kind);
    } else if (navigator.vibrate) {
      navigator.vibrate(kind === "heavy" ? 28 : kind === "medium" ? 16 : 8);
    }
  } catch {
    // ignore
  }
}

export function sendInviteToChat(levelNum) {
  if (window.LagramFwBridge?.sendInviteToChat) {
    try {
      window.LagramFwBridge.sendInviteToChat(levelNum);
      return true;
    } catch {
      return false;
    }
  }
  return false;
}

export function closeGame() {
  if (window.LagramFwBridge?.closeGame) {
    window.LagramFwBridge.closeGame();
  } else if (window.history.length > 1) {
    window.history.back();
  }
}

export function toggleOrientation() {
  if (window.LagramFwBridge?.toggleOrientation) {
    try {
      window.LagramFwBridge.toggleOrientation();
      return true;
    } catch {
      return false;
    }
  }
  // Browser fallback (works when fullscreen/supported)
  try {
    if (screen.orientation?.lock) {
      const target = window.innerWidth > window.innerHeight ? "portrait" : "landscape";
      screen.orientation.lock(target).catch(() => {});
    }
  } catch {
    // ignore
  }
  return false;
}

export function saveLocalCache(key, value) {
  const json = JSON.stringify(value);
  try {
    if (window.LagramFwBridge?.saveLocalCache) {
      window.LagramFwBridge.saveLocalCache(key, json);
    } else {
      localStorage.setItem(`lagram_fw_${key}`, json);
    }
  } catch {
    // ignore
  }
}

export function loadLocalCache(key, fallback = null) {
  try {
    let raw = null;
    if (window.LagramFwBridge?.loadLocalCache) {
      raw = window.LagramFwBridge.loadLocalCache(key);
    } else {
      raw = localStorage.getItem(`lagram_fw_${key}`);
    }
    return raw ? JSON.parse(raw) : fallback;
  } catch {
    return fallback;
  }
}
