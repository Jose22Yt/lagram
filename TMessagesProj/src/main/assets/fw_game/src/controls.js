import { haptic } from "./bridge.js";

/**
 * Conflict-free multi-touch pointer controller + keyboard fallback.
 * - Tracks each touch pointer ID independently (slide freely between Left & Right)
 * - Auto-clears stuck keys/touches on window blur, visibilitychange, or reset()
 * - Never triggers DOM class updates redundantly (60/120 Hz friendly)
 */
export function createControls({ btnLeft, btnRight, btnJump, onInteract, isBlocked }) {
  const state = { left: false, right: false, jumpHeld: false, jumpPressed: false };
  const prevUi = { left: false, right: false, jump: false };
  const keys = new Set();
  const activePointers = new Map(); // pointerId -> 'left' | 'right' | 'jump'

  function sync() {
    const blocked = Boolean(isBlocked?.());
    let l = !blocked && (keys.has("ArrowLeft") || keys.has("KeyA"));
    let r = !blocked && (keys.has("ArrowRight") || keys.has("KeyD"));
    let j = !blocked && (keys.has("ArrowUp") || keys.has("KeyW") || keys.has("Space"));

    if (!blocked) {
      for (const v of activePointers.values()) {
        if (v === "left") l = true;
        else if (v === "right") r = true;
        else if (v === "jump") j = true;
      }
    }

    if (j && !state.jumpHeld) {
      state.jumpPressed = true;
    }
    state.left = l;
    state.right = r;
    state.jumpHeld = j;

    if (prevUi.left !== l) {
      prevUi.left = l;
      btnLeft.classList.toggle("active", l);
    }
    if (prevUi.right !== r) {
      prevUi.right = r;
      btnRight.classList.toggle("active", r);
    }
    if (prevUi.jump !== j) {
      prevUi.jump = j;
      btnJump.classList.toggle("active", j);
    }
  }

  function reset() {
    keys.clear();
    activePointers.clear();
    state.jumpPressed = false;
    state.jumpHeld = false;
    sync();
  }

  function hitAction(el) {
    if (!el) return null;
    if (el === btnLeft || btnLeft.contains(el)) return "left";
    if (el === btnRight || btnRight.contains(el)) return "right";
    if (el === btnJump || btnJump.contains(el)) return "jump";
    return null;
  }

  let cachedLeftRect = null;
  let cachedRightRect = null;

  function invalidateRects() {
    cachedLeftRect = null;
    cachedRightRect = null;
  }

  function ensureRects() {
    if (!cachedLeftRect || !cachedRightRect) {
      cachedLeftRect = btnLeft.getBoundingClientRect();
      cachedRightRect = btnRight.getBoundingClientRect();
    }
  }

  const onDown = (e) => {
    const act = hitAction(e.target);
    if (!act) return;
    if (isBlocked?.()) return;
    e.preventDefault();
    onInteract?.();
    if (act === "left" || act === "right") {
      cachedLeftRect = btnLeft.getBoundingClientRect();
      cachedRightRect = btnRight.getBoundingClientRect();
    }
    activePointers.set(e.pointerId, act);
    haptic(act === "jump" ? "medium" : "light");
    sync();
  };

  const onMove = (e) => {
    if (!activePointers.has(e.pointerId)) return;
    const prev = activePointers.get(e.pointerId);
    if (prev === "left" || prev === "right") {
      ensureRects();
      const rL = cachedLeftRect;
      const rR = cachedRightRect;
      const pad = 20;
      const inBandY = e.clientY >= Math.min(rL.top, rR.top) - pad && e.clientY <= Math.max(rL.bottom, rR.bottom) + pad;
      const inBandX = e.clientX >= rL.left - pad && e.clientX <= rR.right + pad;
      if (inBandX && inBandY) {
        const midX = (rL.right + rR.left) * 0.5;
        // Keep a small hysteresis band to avoid rapid reversals and haptics.
        const next = e.clientX < midX - 4 ? "left" : e.clientX > midX + 4 ? "right" : prev;
        if (next !== prev) {
          activePointers.set(e.pointerId, next);
          haptic("light");
          sync();
        }
      } else {
        // Finger slid completely off the d-pad: release cleanly so character stops
        activePointers.delete(e.pointerId);
        sync();
      }
    }
  };

  const onUp = (e) => {
    if (activePointers.delete(e.pointerId)) {
      sync();
    }
  };

  const onKeyDown = (e) => {
    if (["ArrowLeft", "ArrowRight", "ArrowUp", "Space", "KeyA", "KeyD", "KeyW"].includes(e.code)) {
      if (isBlocked?.()) return;
      e.preventDefault();
      if (keys.has(e.code)) return;
      onInteract?.();
      keys.add(e.code);
      sync();
    }
  };

  const onKeyUp = (e) => {
    if (keys.delete(e.code)) {
      sync();
    }
  };

  const onVisibility = () => {
    if (document.hidden) reset();
  };

  window.addEventListener("pointerdown", onDown, { passive: false });
  window.addEventListener("pointermove", onMove, { passive: true });
  window.addEventListener("pointerup", onUp, { passive: true });
  window.addEventListener("pointercancel", onUp, { passive: true });
  window.addEventListener("keydown", onKeyDown, { passive: false });
  window.addEventListener("keyup", onKeyUp);
  window.addEventListener("blur", reset);
  window.addEventListener("resize", invalidateRects, { passive: true });
  window.addEventListener("orientationchange", invalidateRects, { passive: true });
  document.addEventListener("visibilitychange", onVisibility);

  // Physics consumes the snapshot synchronously once per fixed step.
  const input = { left: false, right: false, jumpHeld: false, jumpPressed: false };
  return {
    getInput() {
      const enabled = !isBlocked?.();
      input.left = enabled && state.left;
      input.right = enabled && state.right;
      input.jumpHeld = enabled && state.jumpHeld;
      input.jumpPressed = enabled && state.jumpPressed;
      state.jumpPressed = false;
      return input;
    },
    reset,
    destroy() {
      window.removeEventListener("pointerdown", onDown);
      window.removeEventListener("pointermove", onMove);
      window.removeEventListener("pointerup", onUp);
      window.removeEventListener("pointercancel", onUp);
      window.removeEventListener("keydown", onKeyDown);
      window.removeEventListener("keyup", onKeyUp);
      window.removeEventListener("blur", reset);
      window.removeEventListener("resize", invalidateRects);
      window.removeEventListener("orientationchange", invalidateRects);
      document.removeEventListener("visibilitychange", onVisibility);
    },
  };
}
