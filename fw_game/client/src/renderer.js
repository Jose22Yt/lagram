/**
 * Ultra-lightweight DPR-scaled Canvas 2D renderer for Fire & Water:
 * - Offscreen static terrain cache (zero per-frame brick redraws)
 * - Pre-baked radial aura sprites (zero per-frame gradient allocations)
 * - Expressive, ground-anchored Fireboy & Watergirl vector sprites
 * - Screen-space Unicode-safe name tags (never splits surrogate pairs or draws 0.42px glyphs)
 * - Smooth Camera Follow + Zoom (1x overview, 1.75x follow, 2.4x close, pinch 1x..3x)
 */

const DOOR_COLORS = {
  blue:   { fill: "#2563eb", hi: "#60a5fa" },
  green:  { fill: "#16a34a", hi: "#4ade80" },
  purple: { fill: "#7c3aed", hi: "#c084fc" },
  red:    { fill: "#dc2626", hi: "#f87171" },
  white:  { fill: "#cbd5e1", hi: "#f8fafc" },
  yellow: { fill: "#ca8a04", hi: "#facc15" },
};

const FLUID_COLORS = {
  fire:  { top: "#ffae42", body: "#e83b1c", glow: "rgba(255,107,53,0.34)" },
  water: { top: "#7dd3fc", body: "#0284c7", glow: "rgba(44,181,255,0.34)" },
  acid:  { top: "#bef264", body: "#4d7c0f", glow: "rgba(132,204,22,0.34)" },
};

export const MIN_ZOOM = 1.0;
export const MAX_ZOOM = 3.0;
const MAX_PARTICLES = 36;

function makeGlowSprite(innerColor, midColor) {
  const c = document.createElement("canvas");
  c.width = 64;
  c.height = 64;
  const g = c.getContext("2d");
  const grad = g.createRadialGradient(32, 32, 3, 32, 32, 31);
  grad.addColorStop(0, innerColor);
  grad.addColorStop(0.5, midColor);
  grad.addColorStop(1, "rgba(0,0,0,0)");
  g.fillStyle = grad;
  g.fillRect(0, 0, 64, 64);
  return c;
}

function makeFloorGlowSprite(innerColor, midColor) {
  const c = document.createElement("canvas");
  c.width = 96;
  c.height = 48;
  const g = c.getContext("2d");
  g.save();
  g.translate(48, 24);
  g.scale(1, 0.42);
  const grad = g.createRadialGradient(0, 0, 4, 0, 0, 42);
  grad.addColorStop(0, innerColor);
  grad.addColorStop(0.55, midColor);
  grad.addColorStop(1, "rgba(0,0,0,0)");
  g.fillStyle = grad;
  g.beginPath();
  g.arc(0, 0, 42, 0, Math.PI * 2);
  g.fill();
  g.restore();
  return c;
}

/**
 * Offscreen pre-baked Minimalist Fire Spirit head (Estilo 2 — no scarf, exact reference curves).
 * Logical space mapped to world units: x in [-0.7, 0.7] (cx = 84), y in [-1.05, 0.25] (origin = 0,0 at chin center).
 */
function makeFireHeadSprite() {
  const c = document.createElement("canvas");
  c.width = 192;
  c.height = 240;
  const g = c.getContext("2d");
  g.save();
  // Map world head-local coords (x: -0.64..0.64, y: -1.10..0.34) into 192x240
  const s = 150;
  g.translate(96, 184);
  g.scale(s, s);

  // Outer soft glowing halo baked right into the sprite
  const halo = g.createRadialGradient(0, -0.22, 0.05, 0, -0.28, 0.68);
  halo.addColorStop(0, "rgba(255, 198, 72, 0.34)");
  halo.addColorStop(0.55, "rgba(244, 78, 43, 0.14)");
  halo.addColorStop(1, "rgba(244, 78, 43, 0)");
  g.fillStyle = halo;
  g.beginPath();
  g.arc(0, -0.28, 0.68, 0, Math.PI * 2);
  g.fill();

  // Main teardrop-flame silhouette (silky S-curve sweeping gracefully back/left when facing right +x)
  const flameGrad = g.createLinearGradient(0.02, 0.08, -0.14, -1.04);
  flameGrad.addColorStop(0.0, "#ffea78");
  flameGrad.addColorStop(0.22, "#ffae30");
  flameGrad.addColorStop(0.50, "#f4622a");
  flameGrad.addColorStop(0.80, "#e23e31");
  flameGrad.addColorStop(1.0, "#d43339");
  g.fillStyle = flameGrad;
  g.beginPath();
  // Bottom rounded chin
  g.moveTo(0.02, 0.06);
  // Front-right rounded cheek rising smoothly into a small right flame lick
  g.bezierCurveTo(0.28, 0.05, 0.39, -0.14, 0.35, -0.34);
  g.bezierCurveTo(0.33, -0.45, 0.27, -0.53, 0.28, -0.63);
  g.bezierCurveTo(0.22, -0.55, 0.17, -0.50, 0.12, -0.48);
  // Center-right secondary flame peak
  g.bezierCurveTo(0.14, -0.59, 0.12, -0.69, 0.06, -0.78);
  g.bezierCurveTo(0.02, -0.67, -0.02, -0.61, -0.06, -0.58);
  // Iconic tall curving main S-flame tongue sweeping up & gently backward (-x)
  g.bezierCurveTo(-0.025, -0.81, -0.215, -0.84, -0.16, -1.05);
  g.bezierCurveTo(-0.33, -0.92, -0.24, -0.72, -0.30, -0.59);
  // Delicate left side lick curving smoothly into plump back cheek
  g.bezierCurveTo(-0.35, -0.64, -0.38, -0.69, -0.39, -0.75);
  g.bezierCurveTo(-0.44, -0.60, -0.41, -0.45, -0.35, -0.33);
  g.bezierCurveTo(-0.38, -0.13, -0.25, 0.05, 0.02, 0.06);
  g.closePath();
  g.fill();

  // Inner luminous golden-amber teardrop flame core (soft radial + gentle licks, zero harsh cut)
  const coreGrad = g.createRadialGradient(0.03, -0.13, 0.04, 0.0, -0.28, 0.44);
  coreGrad.addColorStop(0.0, "#ffd068");
  coreGrad.addColorStop(0.45, "rgba(255, 184, 47, 0.91)");
  coreGrad.addColorStop(0.78, "rgba(255, 134, 42, 0.48)");
  coreGrad.addColorStop(1.0, "rgba(244, 88, 34, 0)");
  g.fillStyle = coreGrad;
  g.beginPath();
  g.moveTo(0.02, 0.04);
  g.bezierCurveTo(0.24, 0.03, 0.30, -0.14, 0.25, -0.32);
  g.bezierCurveTo(0.22, -0.41, 0.17, -0.46, 0.17, -0.53);
  g.bezierCurveTo(0.12, -0.45, 0.08, -0.43, 0.05, -0.42);
  g.bezierCurveTo(0.05, -0.53, 0.00, -0.61, -0.06, -0.69);
  g.bezierCurveTo(-0.09, -0.55, -0.12, -0.46, -0.15, -0.42);
  g.bezierCurveTo(-0.18, -0.46, -0.21, -0.48, -0.23, -0.52);
  g.bezierCurveTo(-0.27, -0.38, -0.28, -0.21, -0.20, -0.08);
  g.bezierCurveTo(-0.14, 0.01, -0.06, 0.04, 0.02, 0.04);
  g.closePath();
  g.fill();

  g.restore();
  return c;
}

/**
 * Offscreen pre-baked Minimalist Water Spirit head (Estilo 2 — no scarf, exact crescent droplet + glossy highlight).
 */
function makeWaterHeadSprite() {
  const c = document.createElement("canvas");
  c.width = 192;
  c.height = 240;
  const g = c.getContext("2d");
  g.save();
  const s = 150;
  g.translate(96, 184);
  g.scale(s, s);

  // Soft aqua outer glow baked right into the sprite
  const halo = g.createRadialGradient(0, -0.20, 0.06, 0, -0.25, 0.64);
  halo.addColorStop(0, "rgba(110, 236, 255, 0.36)");
  halo.addColorStop(0.55, "rgba(38, 178, 236, 0.14)");
  halo.addColorStop(1, "rgba(38, 178, 236, 0)");
  g.fillStyle = halo;
  g.beginPath();
  g.arc(0, -0.25, 0.64, 0, Math.PI * 2);
  g.fill();

  // Main crescent-droplet silhouette (smooth round glowing cheek, gracefully hooked upper crescent tip)
  const dropGrad = g.createLinearGradient(0.24, 0.04, -0.22, -0.92);
  dropGrad.addColorStop(0.0, "#82f1ff");
  dropGrad.addColorStop(0.32, "#3ec8f4");
  dropGrad.addColorStop(0.70, "#2588c2");
  dropGrad.addColorStop(1.0, "#22609c");
  g.fillStyle = dropGrad;
  g.beginPath();
  g.moveTo(0.01, 0.05);
  // Front-right rounded glowing cheek sweeping smoothly upward & slightly curving back at crest
  g.bezierCurveTo(0.25, 0.05, 0.38, -0.11, 0.36, -0.31);
  g.bezierCurveTo(0.34, -0.54, 0.18, -0.75, -0.10, -0.92);
  // One continuous rounded cheek on the back of the droplet.
  g.bezierCurveTo(-0.09, -0.64, -0.36, -0.53, -0.36, -0.29);
  g.bezierCurveTo(-0.36, -0.08, -0.22, 0.05, 0.01, 0.05);
  g.closePath();
  g.fill();

  // Soft translucent aqua bounce inner glow at chin/lower face
  const faceGlow = g.createRadialGradient(0.08, -0.13, 0.02, 0.04, -0.15, 0.34);
  faceGlow.addColorStop(0, "rgba(192, 251, 255, 0.56)");
  faceGlow.addColorStop(0.6, "rgba(86, 214, 248, 0.18)");
  faceGlow.addColorStop(1, "rgba(86, 214, 248, 0)");
  g.fillStyle = faceGlow;
  g.beginPath();
  g.arc(0.04, -0.15, 0.34, 0, Math.PI * 2);
  g.fill();

  // Signature glossy curved droplet highlight tucked neatly inside upper-front forehead
  g.fillStyle = "rgba(232, 252, 255, 0.90)";
  g.beginPath();
  g.moveTo(0.21, -0.49);
  g.bezierCurveTo(0.26, -0.41, 0.28, -0.33, 0.26, -0.28);
  g.bezierCurveTo(0.23, -0.33, 0.21, -0.40, 0.18, -0.47);
  g.quadraticCurveTo(0.19, -0.50, 0.21, -0.49);
  g.closePath();
  g.fill();

  // Tiny secondary droplet dot right under the curved highlight
  g.fillStyle = "rgba(224, 250, 255, 0.86)";
  g.beginPath();
  g.arc(0.26, -0.21, 0.023, 0, Math.PI * 2);
  g.fill();

  // Subtle rim highlight along upper front edge
  g.strokeStyle = "rgba(198, 248, 255, 0.42)";
  g.lineWidth = 0.017;
  g.lineCap = "round";
  g.beginPath();
  g.moveTo(0.31, -0.41);
  g.bezierCurveTo(0.25, -0.59, 0.10, -0.76, -0.09, -0.89);
  g.stroke();

  g.restore();
  return c;
}

// Two compact eye pairs, shared by every pose. Gaze stays independent of the head.
function makeEyes(fire) {
  const c = document.createElement("canvas");
  c.width = 96;
  c.height = 48;
  const g = c.getContext("2d");
  for (const x of [24, 72]) {
    g.fillStyle = fire ? "#762312" : "#063463";
    g.beginPath();
    g.ellipse(x, 24, 17, 22, 0, 0, Math.PI * 2);
    g.fill();
    g.fillStyle = fire ? "#fff8dc" : "#efffff";
    g.beginPath();
    g.ellipse(x, 23, 14, 19, 0, 0, Math.PI * 2);
    g.fill();
    g.fillStyle = fire ? "#562012" : "#062959";
    g.beginPath();
    g.ellipse(x + 3, 24, 9, 14, 0, 0, Math.PI * 2);
    g.fill();
    g.fillStyle = "#fff";
    g.beginPath();
    g.arc(x + 6, 17, 4, 0, Math.PI * 2);
    g.fill();
  }
  return c;
}

// The articulated limbs overlap this small sprite at shoulders and hips.
function makeTorso(fire, gradientStops) {
  const c = document.createElement("canvas");
  c.width = 64;
  c.height = 96;
  const g = c.getContext("2d");
  g.translate(32, 0);
  g.scale(180, 180);
  const grad = g.createLinearGradient(0, 0, 0, .51);
  for (const [t, color] of gradientStops) grad.addColorStop(t, color);
  g.fillStyle = grad;
  g.beginPath();
  g.moveTo(-.053, 0);
  g.lineTo(.053, 0);
  g.quadraticCurveTo(.05, .11, .109, .132);
  g.bezierCurveTo(.169, .18, .105, .27, .14, .405);
  g.bezierCurveTo(.17, .536, -.17, .536, -.14, .405);
  g.bezierCurveTo(-.105, .27, -.169, .18, -.109, .132);
  g.quadraticCurveTo(-.05, .11, -.053, 0);
  g.fill();
  g.fillStyle = fire ? "#fff493bc" : "#baf9ffcc";
  g.beginPath();
  g.moveTo(.012, .364);
  if (fire) {
    g.bezierCurveTo(-.095, .35, -.043, .26, -.057, .238);
    g.lineTo(-.022, .265);
    g.quadraticCurveTo(.014, .235, -.003, .175);
    g.bezierCurveTo(.09, .264, .09, .343, .012, .364);
  } else {
    g.bezierCurveTo(-.09, .36, -.026, .257, .012, .191);
    g.bezierCurveTo(.046, .263, .11, .354, .012, .364);
  }
  g.fill();
  return c;
}

export class GameRenderer {
  constructor(canvas) {
    this.canvas = canvas;
    this.ctx = canvas.getContext("2d", { alpha: false });
    this.terrainCache = null;
    this.cachedLevelNum = -1;
    this.cachedTilePx = 0;
    this.fireGlowSprite = makeGlowSprite("rgba(255, 121, 42, 0.22)", "rgba(255, 92, 36, 0.12)");
    this.waterGlowSprite = makeGlowSprite("rgba(56, 189, 248, 0.34)", "rgba(14, 165, 233, 0.12)");
    this.fireFloorSprite = makeFloorGlowSprite("rgba(255, 178, 76, 0.40)", "rgba(244, 102, 42, 0.15)");
    this.waterFloorSprite = makeFloorGlowSprite("rgba(104, 230, 255, 0.40)", "rgba(32, 168, 228, 0.15)");
    this.fireEyes = makeEyes(true);
    this.waterEyes = makeEyes(false);
    this.fireHeadSprite = makeFireHeadSprite();
    this.waterHeadSprite = makeWaterHeadSprite();

    // Cached local-space elemental gradients (y: -0.78 neck -> 0 feet, zero per-frame alloc)
    const mkGrad = (stops) => {
      const gr = this.ctx.createLinearGradient(0, -0.78, 0, 0.02);
      for (const [t, col] of stops) gr.addColorStop(t, col);
      return gr;
    };
    this.fireGrads = {
      back:  mkGrad([[0, "#f48a28"], [0.42, "#dc4a24"], [1, "#aa2824"]]),
      body: makeTorso(true, [[0, "#ffea76"], [0.22, "#ffb330"], [0.58, "#f36126"], [1, "#c93524"]]),
      front: mkGrad([[0, "#ffb834"], [0.44, "#f45f26"], [1, "#e44823"]]),
    };
    this.waterGrads = {
      back:  mkGrad([[0, "#2ea2d8"], [0.45, "#1b6db0"], [1, "#144880"]]),
      body: makeTorso(false, [[0, "#84f2ff"], [0.24, "#42ccf5"], [0.60, "#2489c6"], [1, "#1a5b9a"]]),
      front: mkGrad([[0, "#48d2f8"], [0.46, "#248ec9"], [1, "#267fc3"]]),
    };
    this.charFx = {
      fire: {
        prevOnGround: true, prevVy: 0, prevVx: 0, prevDead: false, runPhase: 0,
        squash: 0, headLagX: 0, headLagY: 0, headVelX: 0, headVelY: 0, wispDragY: 0,
      },
      water: {
        prevOnGround: true, prevVy: 0, prevVx: 0, prevDead: false, runPhase: 0,
        squash: 0, headLagX: 0, headLagY: 0, headVelX: 0, headVelY: 0, wispDragY: 0,
      },
    };
    this.particles = [];
    this.motes = Array.from({ length: 14 }, () => ({
      x: Math.random() * 32,
      y: Math.random() * 32,
      s: 0.08 + Math.random() * 0.09,
      vy: -0.22 - Math.random() * 0.32,
      a: 0.1 + Math.random() * 0.18,
    }));
    this.bubbles = { fire: null, water: null };
    this.view = {
      baseScale: 16,
      dpr: 1,
      vw: 320,
      vh: 480,
      isLandscape: false,
      padTop: 52,
      padBottom: 14,
      padLeft: 8,
      padRight: 8,
    };
    this.cam = {
      zoom: 1.0,
      targetZoom: 1.0,
      x: 16,
      y: 16,
      manualPanX: 0,
      manualPanY: 0,
      mode: "fit",
    };
  }

  getZoom() {
    return this.cam.targetZoom;
  }

  setZoom(nextZoom, resetPan = false) {
    const z = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, nextZoom));
    this.cam.targetZoom = z;
    if (z <= 1.04) {
      this.cam.mode = "fit";
      this.cam.manualPanX = 0;
      this.cam.manualPanY = 0;
    } else if (z < 2.0) {
      this.cam.mode = "follow";
    } else {
      this.cam.mode = "close";
    }
    if (resetPan) {
      this.cam.manualPanX = 0;
      this.cam.manualPanY = 0;
    }
    return z;
  }

  cycleZoomMode() {
    if (this.cam.targetZoom < 1.25) {
      return this.setZoom(1.4, true);
    }
    if (this.cam.targetZoom < 1.6) {
      return this.setZoom(1.75, true);
    }
    if (this.cam.targetZoom < 2.05) {
      return this.setZoom(2.4, true);
    }
    return this.setZoom(1.0, true);
  }

  panByScreenPixels(dxPx, dyPx) {
    if (this.cam.zoom <= 1.02) return;
    const scale = this.view.baseScale * this.cam.zoom;
    this.cam.manualPanX -= dxPx / scale;
    this.cam.manualPanY -= dyPx / scale;
  }

  resetCamera(world) {
    this.particles.length = 0;
    this.bubbles.fire = this.bubbles.water = null;
    for (const fx of Object.values(this.charFx)) {
      fx.prevDead = fx.prevOnGround = false;
      fx.prevVx = fx.prevVy = fx.runPhase = fx.squash = fx.wispDragY = 0;
      fx.headLagX = fx.headLagY = fx.headVelX = fx.headVelY = 0;
    }
    this.cam.manualPanX = 0;
    this.cam.manualPanY = 0;
    if (world) {
      this.cam.x = world.w * 0.5;
      this.cam.y = world.h * 0.5;
      this.snapCamera = true;
    }
  }

  showBubble(role, emoji, text, durationMs = 2800) {
    const key = role === "water" ? "water" : "fire";
    const now = performance.now();
    this.bubbles[key] = {
      emoji: emoji || "",
      text: String(text || "").slice(0, 26),
      createdAt: now,
      expiresAt: now + durationMs,
    };
  }

  _readSafeInsets() {
    const cs = getComputedStyle(document.documentElement);
    const parse = (prop) => {
      const v = parseFloat(cs.getPropertyValue(prop));
      return Number.isFinite(v) ? v : 0;
    };
    return {
      top: parse("--safe-t"),
      bottom: parse("--safe-b"),
      left: parse("--safe-l"),
      right: parse("--safe-r"),
    };
  }

  resize(world) {
    const vv = window.visualViewport;
    const vw = Math.max(180, Math.round(vv ? vv.width : window.innerWidth));
    const vh = Math.max(180, Math.round(vv ? vv.height : window.innerHeight));

    // Bound full-screen fill cost on high-density phones and tablets.
    // Reduce fill cost at Android LIGHT while keeping input and motion at 60 Hz.
    const budget = this.limited ? 400000 : this.warm ? 520000 : 720000;
    const dpr = this.mini ? 1 : Math.min(window.devicePixelRatio || 1, this.limited ? 1 : this.warm ? 1.25 : 1.5,
      Math.sqrt(budget / (vw * vh)));
    const width = Math.round(vw * dpr), height = Math.round(vh * dpr);
    const changed = this.canvas.width !== width || this.canvas.height !== height;
    if (this.canvas.width !== width) this.canvas.width = width;
    if (this.canvas.height !== height) this.canvas.height = height;
    if (this.view.vw !== vw || this.view.vh !== vh || !this.canvas.style.width) {
      this.canvas.style.width = `${vw}px`;
      this.canvas.style.height = `${vh}px`;
    }

    const safe = this._readSafeInsets();
    const isLandscape = vw > vh;

    // Maximize playfield cleanly while keeping top HUD clear
    const padTop = this.mini ? 0 : safe.top + (vw <= 455 ? 120 : vw <= 540 ? 88 : isLandscape ? 44 : 84);
    const padBottom = this.mini ? 0 : safe.bottom + (isLandscape ? 8 : 112);
    const padLeft = this.mini ? 0 : safe.left + (isLandscape ? 16 : 8);
    const padRight = this.mini ? 0 : safe.right + (isLandscape ? 16 : 8);

    const availW = Math.max(120, vw - padLeft - padRight);
    const availH = Math.max(120, vh - padTop - padBottom);
    const baseScale = Math.min(availW / world.w, availH / world.h);

    const old = this.view;
    this.view = {
      baseScale,
      dpr,
      vw,
      vh,
      isLandscape,
      padTop,
      padBottom,
      padLeft,
      padRight,
    };
    if (changed || Object.keys(this.view).some(key => this.view[key] !== old[key])) {
      this.invalidBackdrop = true;
      return true;
    }
    return false;
  }

  spawnBurst(wx, wy, color, count = 10, speed = 4.0) {
    if (this.mini) return;
    const n = Math.min(count, this.limited ? 3 : this.warm ? 6 : 12);
    for (let i = 0; i < n; i++) {
      if (this.particles.length >= MAX_PARTICLES) {
        this.particles.shift();
      }
      const ang = (Math.PI * 2 * i) / n + (Math.random() - 0.5) * 0.5;
      const spd = speed * (0.4 + Math.random() * 0.75);
      this.particles.push({
        x: wx,
        y: wy,
        vx: Math.cos(ang) * spd,
        vy: Math.sin(ang) * spd - 1.1,
        life: 0.3 + Math.random() * 0.28,
        maxLife: 0.58,
        r: 0.08 + Math.random() * 0.08,
        color,
      });
    }
  }

  _buildTerrainCache(world, targetTilePx) {
    const s = Math.max(8, Math.min(44, Math.round(targetTilePx)));
    const c = document.createElement("canvas");
    c.width = Math.ceil(world.w * s);
    c.height = Math.ceil(world.h * s);
    const g = c.getContext("2d", { alpha: false });

    const bgGrad = g.createLinearGradient(0, 0, 0, c.height);
    bgGrad.addColorStop(0, "#1c222d");
    bgGrad.addColorStop(0.5, "#151a23");
    bgGrad.addColorStop(1, "#10141c");
    g.fillStyle = bgGrad;
    g.fillRect(0, 0, c.width, c.height);

    // Subtle stone masonry lines
    g.strokeStyle = "rgba(255,255,255,0.032)";
    g.lineWidth = Math.max(1, s * 0.04);
    g.beginPath();
    for (let row = 0; row < world.h; row++) {
      const yy = row * s;
      g.moveTo(0, yy);
      g.lineTo(c.width, yy);
      const offset = row % 2 === 0 ? 0 : s;
      for (let col = -1; col < world.w; col += 2) {
        const xx = col * s + offset;
        g.moveTo(xx, yy);
        g.lineTo(xx, yy + s);
      }
    }
    g.stroke();

    for (const h of world.hangs) {
      const left = (h.x - h.w / 2) * s, top = (h.y - h.h / 2) * s;
      g.fillStyle = "#53657d";
      g.fillRect(left, top, h.w * s, h.h * s);
      g.fillStyle = "#abcbe4";
      g.fillRect(left, top, h.w * s, .09 * s);
    }

    for (const b of world.blocks) {
      const bx = (b.x - b.w * 0.5) * s;
      const by = (b.y - b.h * 0.5) * s;
      const bw = b.w * s;
      const bh = b.h * s;

      const grad = g.createLinearGradient(bx, by, bx, by + bh);
      grad.addColorStop(0, "#53657d");
      grad.addColorStop(.38, "#39465c");
      grad.addColorStop(1, "#273043");
      g.fillStyle = grad;
      g.fillRect(bx, by, bw, bh);

      g.fillStyle = "rgba(255,255,255,0.14)";
      g.fillRect(bx, by, bw, Math.max(1.5, s * 0.11));
      g.fillStyle = "rgba(0,0,0,0.34)";
      g.fillRect(bx, by + bh - Math.max(1.5, s * 0.12), bw, Math.max(1.5, s * 0.12));
      g.strokeStyle = "rgba(15, 23, 42, 0.55)";
      g.lineWidth = Math.max(1, s * 0.04);
      g.strokeRect(bx + 0.5, by + 0.5, bw - 1, bh - 1);

      if (b.variant === 1 || b.variant === 3) {
        g.fillStyle = "rgba(134, 239, 172, 0.18)";
        g.fillRect(bx + bw * 0.1, by, bw * 0.45, Math.max(2, s * 0.14));
      } else if (b.variant === 2 || b.variant === 4) {
        g.strokeStyle = "rgba(15, 23, 42, 0.45)";
        g.beginPath();
        g.moveTo(bx + bw * 0.25, by + bh * 0.2);
        g.lineTo(bx + bw * 0.52, by + bh * 0.55);
        g.lineTo(bx + bw * 0.72, by + bh * 0.8);
        g.stroke();
      }
    }

    for (const sl of world.slopes) {
      g.beginPath();
      sl.verts.forEach(([vx, vy], idx) => {
        if (idx === 0) g.moveTo(vx * s, vy * s);
        else g.lineTo(vx * s, vy * s);
      });
      g.closePath();
      const sg = g.createLinearGradient(0, sl.minY * s, 0, sl.maxY * s);
      sg.addColorStop(0, "#515c6d");
      sg.addColorStop(1, "#2f3644");
      g.fillStyle = sg;
      g.fill();
      g.strokeStyle = "rgba(15,23,42,0.55)";
      g.lineWidth = Math.max(1, s * 0.04);
      g.stroke();

      if (sl.isFloorRamp) {
        g.beginPath();
        g.moveTo(sl.rampL[0] * s, sl.rampL[1] * s);
        g.lineTo(sl.rampR[0] * s, sl.rampR[1] * s);
        g.strokeStyle = "rgba(255,255,255,0.22)";
        g.lineWidth = Math.max(1.5, s * 0.08);
        g.stroke();
      }
    }

    this.terrainCache = c;
    this.cachedLevelNum = world.level.n;
    this.cachedTilePx = s;
  }

  render(world, timeSec, dt, meta) {
    const ctx = this.ctx;
    const { baseScale, dpr, vw, vh, padTop, padBottom, padLeft, padRight } = this.view;

    const zk = 1 - Math.exp(-10 * dt);
    this.cam.zoom += (this.cam.targetZoom - this.cam.zoom) * zk;
    if (Math.abs(this.cam.zoom - this.cam.targetZoom) < 0.002) {
      this.cam.zoom = this.cam.targetZoom;
    }

    const scale = baseScale * this.cam.zoom;
    const availW = Math.max(120, vw - padLeft - padRight);
    const availH = Math.max(120, vh - padTop - padBottom);
    const viewCenterX = padLeft + availW * 0.5;
    const viewCenterY = padTop + availH * 0.5;

    let targetX = world.w * 0.5;
    let targetY = world.h * 0.5;
    if (this.cam.zoom > 1.04) {
      const me = world.players[meta.myRole];
      if (me) {
        targetX = me.x + this.cam.manualPanX;
        targetY = me.y + this.cam.manualPanY;
      }
      const halfVisW = Math.min(world.w * 0.5, (availW * 0.5) / scale);
      const halfVisH = Math.min(world.h * 0.5, (availH * 0.5) / scale);
      const clampedX = Math.max(halfVisW, Math.min(world.w - halfVisW, targetX));
      const clampedY = Math.max(halfVisH, Math.min(world.h - halfVisH, targetY));
      // Only clamp intentional panning. Following a wall must not accumulate an offset.
      if (me && this.cam.manualPanX) this.cam.manualPanX = clampedX - me.x;
      if (me && this.cam.manualPanY) this.cam.manualPanY = clampedY - me.y;
      targetX = clampedX;
      targetY = clampedY;
      // Keep feet clear of the d-pad and jump button near the bottom corners.
      if (me && this.view.isLandscape && !this.cam.manualPanY) {
        const px = viewCenterX + (me.x - targetX) * scale;
        const edge = Math.min(px - padLeft - 180, vw - padRight - px - 98);
        const inset = Math.max(0, Math.min(1, 1 - edge / 36)) * Math.min(98, availH * .34);
        targetY = Math.min(world.h, Math.max(targetY, me.y + me.h / 2 - (availH / 2 - inset) / scale));
      }
    } else {
      this.cam.manualPanX = 0;
      this.cam.manualPanY = 0;
    }

    const ck = this.snapCamera ? 1 : 1 - Math.exp(-8 * dt);
    this.cam.x += (targetX - this.cam.x) * ck;
    // Absorb small vertical changes from steps and short jumps.
    const dy = targetY - this.cam.y;
    const slack = !this.snapCamera && this.cam.zoom > 1.04 && !this.cam.manualPanY ? .42 : 0;
    this.cam.y += Math.sign(dy) * Math.max(0, Math.abs(dy) - slack) * ck;
    if (Math.abs(targetX - this.cam.x) < .001) this.cam.x = targetX;
    if (Math.abs(dy) < .001) this.cam.y = targetY;

    this.snapCamera = false;
    const desiredTilePx = Math.max(8, Math.min(44, Math.ceil(baseScale * Math.max(1, this.cam.targetZoom) * dpr)));
    if (
      !this.terrainCache ||
      this.cachedLevelNum !== world.level.n ||
      this.cachedTilePx === 0 ||
      (!this.mini && Math.abs(this.cachedTilePx - desiredTilePx) >= 8)
    ) {
      this._buildTerrainCache(world, desiredTilePx);
    }

    ctx.save();
    ctx.scale(dpr, dpr);



    const offX = viewCenterX - this.cam.x * scale;
    const offY = viewCenterY - this.cam.y * scale;
    const fieldW = world.w * scale;
    const fieldH = world.h * scale;
    const clipX = Math.ceil(Math.max(padLeft, offX) * dpr) / dpr;
    const clipY = Math.ceil(Math.max(padTop, offY) * dpr) / dpr;
    const clipW = Math.max(0, Math.floor(Math.min(padLeft + availW, offX + fieldW) * dpr) / dpr - clipX);
    const clipH = Math.max(0, Math.floor(Math.min(padTop + availH, offY + fieldH) * dpr) / dpr - clipY);
    // A canvas retains its margins. Repaint them only when the field moves.
    if (this.invalidBackdrop || this.left !== clipX || this.top !== clipY ||
        this.fieldWidth !== clipW || this.fieldHeight !== clipH) {
      ctx.fillStyle = "#0b0f17";
      ctx.fillRect(0, 0, vw, vh);
      this.invalidBackdrop = false;
      this.left = clipX;
      this.top = clipY;
      this.fieldWidth = clipW;
      this.fieldHeight = clipH;
    }
    ctx.save();
    ctx.beginPath();
    ctx.rect(clipX, clipY, clipW, clipH);
    ctx.clip();

    // Cached static terrain
    ctx.drawImage(this.terrainCache, offX, offY, fieldW, fieldH);

    // Transform into grid coordinates
    ctx.translate(offX, offY);
    ctx.scale(scale, scale);

    // Lightweight floating dust motes
    ctx.fillStyle = "#fff4d6";
    for (let i = 0; i < (this.mini || this.limited ? 0 : this.warm ? 5 : this.motes.length); i++) {
      const m = this.motes[i];
      m.y += m.vy * dt;
      if (m.y < 0) {
        m.y = world.h;
        m.x = Math.random() * world.w;
      }
      ctx.globalAlpha = m.a;
      ctx.fillRect(m.x, m.y, m.s, m.s);
    }

    ctx.globalAlpha = 1;

    // Door rails
    for (let i = 0; i < world.doors.length; i++) {
      const d = world.doors[i];
      const col = DOOR_COLORS[d.c] || DOOR_COLORS.white;
      ctx.save();
      ctx.strokeStyle = col.hi;
      ctx.globalAlpha = 0.28;
      ctx.lineWidth = 0.1;
      ctx.setLineDash([0.28, 0.24]);
      ctx.beginPath();
      ctx.moveTo(d.px, d.py);
      ctx.lineTo(d.ax, d.ay);
      ctx.stroke();
      ctx.restore();
    }

    // Exit gates
    this._drawGate(ctx, world.gates.fire[0], world.gates.fire[1], "fire", world.players.fire.atGate, timeSec);
    this._drawGate(ctx, world.gates.water[0], world.gates.water[1], "water", world.players.water.atGate, timeSec);

    // Fluids
    for (let i = 0; i < world.fluids.length; i++) {
      const f = world.fluids[i];
      const col = FLUID_COLORS[f.t];
      const wave = Math.sin(timeSec * 3.2 + f.x * .65) * .04;
      ctx.fillStyle = col.body;
      ctx.fillRect(f.x - 0.5, f.y - 0.44 + wave, 1.02, 0.64);
      ctx.fillStyle = col.top;
      ctx.fillRect(f.x - 0.5, f.y - 0.5 + wave, 1.02, 0.14);
      ctx.fillStyle = col.glow;
      ctx.fillRect(f.x - 0.5, f.y - 0.49 + wave, 1.02, 0.19);
    }

    // Pressure plates
    for (let i = 0; i < world.plates.length; i++) {
      const pl = world.plates[i];
      const col = DOOR_COLORS[pl.c] || DOOR_COLORS.white;
      const drop = pl.active ? 0.14 : 0;
      ctx.fillStyle = "#1e293b";
      ctx.fillRect(pl.x - 0.9, pl.y + 0.28, 1.8, 0.24);
      ctx.fillStyle = pl.active ? col.hi : col.fill;
      ctx.fillRect(pl.x - 0.78, pl.y + 0.08 + drop, 1.56, 0.22);
      ctx.fillStyle = pl.active ? "#fff" : col.hi;
      ctx.fillRect(pl.x - .35, pl.y + .08 + drop, .7, .08);
    }

    // Levers
    for (let i = 0; i < world.levers.length; i++) {
      const l = world.levers[i];
      const col = DOOR_COLORS[l.c] || DOOR_COLORS.white;
      ctx.fillStyle = "#334155";
      ctx.fillRect(l.x - 0.34, l.y + 0.26, 0.68, 0.24);
      const angle = l.active ? 0.58 : -0.58;
      ctx.save();
      ctx.translate(l.x, l.y + 0.3);
      ctx.rotate(angle);
      ctx.fillStyle = "#cbd5e1";
      ctx.fillRect(-0.08, -0.78, 0.16, 0.78);
      ctx.fillStyle = l.active ? col.hi : col.fill;
      ctx.beginPath();
      ctx.arc(0, -0.82, 0.2, 0, Math.PI * 2);
      ctx.fill();
      ctx.restore();
    }

    // Moving doors / platforms
    for (let i = 0; i < world.doors.length; i++) {
      const d = world.doors[i];
      const col = DOOR_COLORS[d.c] || DOOR_COLORS.white;
      const bx = d.x - d.w * 0.5;
      const by = d.y - d.h * 0.5;
      ctx.fillStyle = col.fill;
      roundRectPath(ctx, bx + 0.03, by + 0.03, d.w - 0.06, d.h - 0.06, 0.14);
      ctx.fill();
      ctx.strokeStyle = col.hi;
      ctx.lineWidth = 0.08;
      ctx.stroke();
      ctx.fillStyle = d.active ? "#ffffff" : "rgba(255,255,255,0.45)";
      ctx.beginPath();
      ctx.arc(d.x, d.y, 0.14, 0, Math.PI * 2);
      ctx.fill();
    }

    // Movable crates & stone balls
    for (let i = 0; i < world.movables.length; i++) {
      const m = world.movables[i];
      ctx.save();
      ctx.translate(m.x, m.y);
      if (m.k === "ball") {
        ctx.rotate(m.rot);
        ctx.fillStyle = "#475569";
        ctx.beginPath();
        ctx.arc(0, 0, m.size * 0.5, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = "#94a3b8";
        ctx.beginPath();
        ctx.arc(-0.12, -0.12, m.size * 0.26, 0, Math.PI * 2);
        ctx.fill();
        ctx.strokeStyle = "rgba(255,255,255,0.22)";
        ctx.lineWidth = 0.07;
        ctx.beginPath();
        ctx.moveTo(-0.26, 0);
        ctx.lineTo(0.26, 0);
        ctx.stroke();
      } else {
        const hs = m.size * 0.5;
        ctx.fillStyle = "#855834";
        roundRectPath(ctx, -hs, -hs, m.size, m.size, 0.12);
        ctx.fill();
        ctx.strokeStyle = "#b07d50";
        ctx.lineWidth = 0.08;
        ctx.stroke();
        ctx.beginPath();
        ctx.moveTo(-hs + 0.12, -hs + 0.12);
        ctx.lineTo(hs - 0.12, hs - 0.12);
        ctx.moveTo(hs - 0.12, -hs + 0.12);
        ctx.lineTo(-hs + 0.12, hs - 0.12);
        ctx.stroke();
      }
      ctx.restore();
    }

    // Skip off-camera sprites, including their glow margin.
    const visibleTop = (clipY - offY) / scale - 2;
    const visibleBottom = visibleTop + clipH / scale + 4;
    const visibleLeft = (clipX - offX) / scale - 2;
    const visibleRight = visibleLeft + clipW / scale + 4;
    // Diamonds
    for (let i = 0; i < world.diamonds.length; i++) {
      const dm = world.diamonds[i];
      if (dm.collected || dm.y < visibleTop || dm.y > visibleBottom ||
          dm.x < visibleLeft || dm.x > visibleRight) continue;
      const bob = Math.sin(timeSec * 3.8 + dm.id * 1.1) * 0.08;
      const isFire = dm.t === "fire";
      ctx.save();
      ctx.translate(dm.x, dm.y + bob);
      ctx.drawImage(isFire ? this.fireGlowSprite : this.waterGlowSprite, -0.62, -0.62, 1.24, 1.24);
      ctx.beginPath();
      ctx.moveTo(0, -0.34);
      ctx.lineTo(0.27, 0);
      ctx.lineTo(0, 0.34);
      ctx.lineTo(-0.27, 0);
      ctx.closePath();
      ctx.fillStyle = isFire ? "#ff5722" : "#00b0ff";
      ctx.fill();
      ctx.fillStyle = "#ffffffaa";
      ctx.fillRect(-.09, -.16, .1, .12);
      ctx.strokeStyle = isFire ? "#ffd180" : "#b3e5fc";
      ctx.lineWidth = 0.06;
      ctx.stroke();
      ctx.restore();
    }

    // Players
    const order = meta.myRole === "fire" ? ["water", "fire"] : ["fire", "water"];
    for (const role of order) {
      const p = world.players[role];
      if (p.x < visibleLeft || p.x > visibleRight || p.y < visibleTop || p.y > visibleBottom) continue;
      const isMe = role === meta.myRole;
      const alpha = !isMe && !meta.partnerOnline ? 0.66 : 1;
      this._drawCharacter(ctx, p, timeSec, dt, alpha);
    }

    // Floating quick-chat speech bubbles
    const nowMs = performance.now();
    for (const role of ["fire", "water"]) {
      const b = this.bubbles[role];
      if (!b) continue;
      if (nowMs >= b.expiresAt) {
        this.bubbles[role] = null;
        continue;
      }
      const p = world.players[role];
      if (p && !p.dead) {
        this._drawSpeechBubble(ctx, p.x, p.y - 1.55, role, b, nowMs, scale,
            (clipX - offX) / scale, (clipY - offY) / scale, clipW, clipH);
      }
    }

    // Particles
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const pt = this.particles[i];
      pt.life -= dt;
      if (pt.life <= 0) {
        this.particles.splice(i, 1);
        continue;
      }
      pt.x += pt.vx * dt;
      pt.y += pt.vy * dt;
      pt.vy += 9.5 * dt;
      const a = Math.max(0, pt.life / pt.maxLife);
      ctx.globalAlpha = a;
      ctx.fillStyle = pt.color;
      ctx.fillRect(pt.x - pt.r, pt.y - pt.r, pt.r * 2, pt.r * 2);
      ctx.globalAlpha = 1;
    }

    ctx.restore();

    // Off-screen partner arrow indicator when zoomed in
    if (this.cam.zoom > 1.15 && meta.partnerOnline) {
      const peerRole = meta.myRole === "fire" ? "water" : "fire";
      const peer = world.players[peerRole];
      if (peer && !peer.dead) {
        const psx = offX + peer.x * scale;
        const psy = offY + peer.y * scale;
        const margin = 16;
        const minX = clipX + margin;
        const maxX = clipX + clipW - margin;
        const minY = clipY + margin;
        const maxY = clipY + clipH - margin;
        if (psx < clipX || psx > clipX + clipW || psy < clipY || psy > clipY + clipH) {
          const cx = Math.max(minX, Math.min(maxX, psx));
          const cy = Math.max(minY, Math.min(maxY, psy));
          const ang = Math.atan2(psy - cy, psx - cx);
          const col = peerRole === "fire" ? "#ff6b35" : "#2cb5ff";
          ctx.save();
          ctx.translate(cx, cy);
          ctx.rotate(ang);
          ctx.fillStyle = col;
          ctx.strokeStyle = "rgba(8, 12, 20, 0.85)";
          ctx.lineWidth = 2;
          ctx.beginPath();
          ctx.moveTo(9, 0);
          ctx.lineTo(-6, -6);
          ctx.lineTo(-3, 0);
          ctx.lineTo(-6, 6);
          ctx.closePath();
          ctx.fill();
          ctx.stroke();
          ctx.restore();
        }
      }
    }

    // Crisp playfield border (no rounded path tessellation)
    ctx.strokeStyle = "rgba(255,255,255,0.11)";
    ctx.lineWidth = 1;
    ctx.strokeRect(clipX + 0.5, clipY + 0.5, Math.max(0, clipW - 1), Math.max(0, clipH - 1));

    ctx.restore();
  }

  _drawGate(ctx, x, y, role, active, timeSec) {
    const isFire = role === "fire";
    const color = isFire ? "#ff6b35" : "#2cb5ff";
    const inner = active ? (isFire ? "#ffd166" : "#a5f3fc") : "#111827";
    const pulse = active ? 0.45 + 0.14 * Math.sin(timeSec * 7) : 0.1;

    ctx.save();
    ctx.translate(x, y);
    ctx.fillStyle = isFire ? `rgba(255,107,53,${pulse})` : `rgba(44,181,255,${pulse})`;
    ctx.beginPath();
    ctx.arc(0, 0, 1.12, 0, Math.PI * 2);
    ctx.fill();

    ctx.fillStyle = "#334155";
    ctx.beginPath();
    ctx.arc(0, -0.1, 0.85, Math.PI, 0);
    ctx.lineTo(0.85, 0.95);
    ctx.lineTo(-0.85, 0.95);
    ctx.closePath();
    ctx.fill();
    ctx.strokeStyle = color;
    ctx.lineWidth = 0.12;
    ctx.stroke();

    ctx.fillStyle = inner;
    ctx.beginPath();
    ctx.arc(0, -0.05, 0.62, Math.PI, 0);
    ctx.lineTo(0.62, 0.92);
    ctx.lineTo(-0.62, 0.92);
    ctx.closePath();
    ctx.fill();

    ctx.fillStyle = color;
    ctx.beginPath();
    if (isFire) {
      ctx.moveTo(0, -0.52);
      ctx.quadraticCurveTo(0.32, -0.15, 0, 0.18);
      ctx.quadraticCurveTo(-0.32, -0.15, 0, -0.52);
    } else {
      ctx.moveTo(0, -0.5);
      ctx.quadraticCurveTo(0.3, -0.05, 0, 0.22);
      ctx.quadraticCurveTo(-0.3, -0.05, 0, -0.5);
    }
    ctx.fill();
    ctx.restore();
  }

  _drawCharacter(ctx, p, timeSec, dt, alpha) {
    const isFire = p.role === "fire";
    const fx = this.charFx[p.role];

    // Trigger lightweight elemental smoke/vapor burst once on death (matches death_smoke feel)
    if (p.dead) {
      if (!fx.prevDead) {
        this.spawnBurst(p.x, p.y - 0.1, isFire ? "#ff9248" : "#70e2ff", 12, 3.2);
      }
      fx.prevDead = true;
      fx.prevOnGround = false;
      fx.prevVx = 0;
      fx.prevVy = 0;
      fx.runPhase = 0;
      return;
    }
    fx.prevDead = false;

    const safeDt = Math.max(0, Math.min(0.05, dt || 0.016));
    const absVx = Math.abs(p.vx);
    const speedRatio = Math.min(1, absVx / 5.5);
    // Velocity-matched run cadence: at sprint (5.5 u/s) -> ~23.1 rad/s (~0.27s/cycle = 8f@30fps)
    if (p.onGround && absVx > 0.12) {
      fx.runPhase = (fx.runPhase + safeDt * Math.min(23.6, absVx * 4.2)) % (Math.PI * 2);
    } else if (p.onGround && absVx <= 0.12) {
      fx.runPhase = 0;
    }
    const runPhase = fx.runPhase;
    const footY = p.h * 0.5; // exact bottom of hitbox
    const dir = p.dir < 0 ? -1 : 1;

    // --- 2-layer physics: takeoff stretch, landing squash + dust, decoupled world-space head spring ---
    if (fx.prevOnGround && !p.onGround && p.vy < -1.5) {
      fx.squash = -0.10; // vertical anticipation stretch on jump launch
      fx.headVelY += 1.35; // head briefly lags downward behind takeoff
    } else if (!fx.prevOnGround && p.onGround && fx.prevVy > 1.8) {
      fx.squash = Math.min(0.18, fx.prevVy * 0.014);
      fx.headVelY += Math.min(2.5, fx.prevVy * 0.21); // head dips on landing impact
      if (fx.prevVy > 5.0) {
        this.spawnBurst(p.x, p.y + footY - 0.04, isFire ? "rgba(255,190,120,0.65)" : "rgba(170,235,255,0.65)", 4, 1.8);
      }
    }

    // Horizontal acceleration impulse in world space (zero snap when reversing direction!)
    const dvx = p.vx - fx.prevVx;
    fx.headVelX -= Math.max(-18, Math.min(18, dvx)) * 0.065;

    // Critically-damped spring pulling decoupled head back atop bare neck
    const k = 135;
    const damp = 14.5;
    fx.headVelX += (-k * fx.headLagX - damp * fx.headVelX) * safeDt;
    fx.headVelY += (-k * fx.headLagY - damp * fx.headVelY) * safeDt;
    fx.headLagX = Math.max(-0.075, Math.min(0.075, fx.headLagX + fx.headVelX * safeDt));
    fx.headLagY = Math.max(-0.065, Math.min(0.075, fx.headLagY + fx.headVelY * safeDt));

    // Smooth vertical elemental drag: rising (vy < 0) pulls flame DOWN (+y), falling (vy > 0) pulls UP (-y)
    const targetDragY = p.onGround ? 0 : Math.max(-0.36, Math.min(0.36, -p.vy * 0.044));
    fx.wispDragY += (targetDragY - fx.wispDragY) * (1 - Math.exp(-12 * safeDt));

    fx.prevOnGround = p.onGround;
    fx.prevVx = p.vx;
    fx.prevVy = p.vy;
    fx.squash *= Math.exp(-15 * safeDt);
    if (Math.abs(fx.squash) < 0.002) fx.squash = 0;

    // Smooth idle breathing blend (no jump when speedRatio crosses 0.08) + double-frequency run bounce
    const idleWeight = p.onGround ? Math.max(0, 1 - speedRatio * 4) : 0;
    const idleBreath = Math.sin(timeSec * 3.0 + (isFire ? 0 : 1.7)) * 0.015 * idleWeight;
    const runBob = p.onGround
      ? Math.max(0, Math.sin(runPhase * 2 - 0.6)) * 0.042 * speedRatio
      : 0;

    // Air state blends: rising (-1..0) vs falling (0..1)
    const airRise = !p.onGround ? Math.max(0, Math.min(1, -p.vy / 6.5)) : 0;
    const airFall = !p.onGround ? Math.max(0, Math.min(1, p.vy / 7.5)) : 0;

    // --- 8-phase articulated leg solver (idle A-stance -> 8-phase cycle -> rising tuck -> falling brace) ---
    const hipY = -0.34 + idleBreath * 0.3 + Math.max(0, fx.squash) * 0.08;
    const shY = -0.63 + idleBreath * 0.8 + Math.max(0, fx.squash) * 0.13;
    const neckTopY = -0.77 + idleBreath + Math.max(0, fx.squash) * 0.13;

    // Back leg phase = runPhase + PI (exact alternating gait)
    const pF = runPhase;
    const sinF = Math.sin(pF);
    const cosF = Math.cos(pF);
    const sinB = -sinF;
    const cosB = -cosF;

    // Foot targets (blended cleanly from idle A-stance at speedRatio=0 to full 8-phase stride at 1)
    let fFootX, fFootY, fToePitch, fKneeBend;
    let bFootX, bFootY, bToePitch, bKneeBend;

    if (p.onGround) {
      const strideX = 0.25 * speedRatio;
      const liftPhase = Math.cos(pF - .35);
      const liftH = 0.125 * speedRatio;
      // Front leg
      const fIdleX = 0.125;
      const fSwingX = sinF * strideX + 0.025 * speedRatio;
      fFootX = fIdleX + (fSwingX - fIdleX) * speedRatio;
      const fLift = Math.max(0, liftPhase) * liftH;
      fFootY = -fLift;
      // Toe tips down when pushing off behind, heel leads forward
      fToePitch = (-sinF * 0.28 + 0.05) * speedRatio;
      fKneeBend = 0.015 + Math.max(0, cosF) * 0.095 * speedRatio + Math.max(0, fx.squash) * 0.22;

      // Back leg
      const bIdleX = -0.125;
      const bSwingX = sinB * strideX + 0.015 * speedRatio;
      bFootX = bIdleX + (bSwingX - bIdleX) * speedRatio;
      const bLift = Math.max(0, -liftPhase) * liftH;
      bFootY = -bLift;
      bToePitch = (-sinB * 0.28 + 0.05) * speedRatio;
      bKneeBend = 0.015 + Math.max(0, cosB) * 0.095 * speedRatio + Math.max(0, fx.squash) * 0.22;
    } else {
      // Dynamic air poses matching original game rising/falling silhouettes
      fFootX = 0.14 * (1 - airRise * 0.15) + airFall * 0.05;
      fFootY = -0.05 - airRise * 0.11 + airFall * 0.02;
      fToePitch = airRise * 0.42 - airFall * 0.18;
      fKneeBend = 0.05 + airRise * 0.10 + airFall * 0.03;

      bFootX = -0.15 - airRise * 0.07 - airFall * 0.04;
      bFootY = -0.02 - airRise * 0.04 + airFall * 0.03;
      bToePitch = 0.35 * airRise + 0.15 * airFall;
      bKneeBend = 0.04 + airRise * 0.05 + airFall * 0.04;
    }

    // Forward knee positions (always bend smoothly forward in +x facing space)
    const fHipX = 0.055;
    const bHipX = -0.055;
    const fKneeX = (fHipX + fFootX) * 0.5 + fKneeBend;
    const fKneeY = (hipY + fFootY) * 0.5 - fKneeBend * 0.28;
    const bKneeX = (bHipX + bFootX) * 0.5 + bKneeBend;
    const bKneeY = (hipY + bFootY) * 0.5 - bKneeBend * 0.28;

    ctx.save();
    ctx.globalAlpha = alpha;
    // Anchor at feet so squash/tilt/lean never clips or floats off terrain
    ctx.translate(p.x, p.y + footY);

    // Pre-baked glowing elemental floor ring + dynamic foot-anchored contact shadows (flat on ground)
    if (p.onGround) {
      ctx.drawImage(
        isFire ? this.fireFloorSprite : this.waterFloorSprite,
        -0.72,
        -0.21,
        1.44,
        0.46
      );
      const bShAlpha = Math.max(0, 1 + bFootY / 0.10) * 0.28;
      const fShAlpha = Math.max(0, 1 + fFootY / 0.10) * 0.28;
      ctx.fillStyle = isFire ? "#2a0e06" : "#072038";
      if (bShAlpha > 0.01) {
        ctx.globalAlpha = alpha * bShAlpha;
        ctx.beginPath();
        ctx.ellipse((bFootX - 0.01) * dir, -0.01, 0.068, 0.022, 0, 0, Math.PI * 2);
        ctx.fill();
      }
      if (fShAlpha > 0.01) {
        ctx.globalAlpha = alpha * fShAlpha;
        ctx.beginPath();
        ctx.ellipse((fFootX + 0.01) * dir, -0.01, 0.068, 0.022, 0, 0, Math.PI * 2);
        ctx.fill();
      }
      ctx.globalAlpha = alpha;
    }

    // Soft ambient radial aura behind spirit (pre-baked sprite)
    ctx.drawImage(
      isFire ? this.fireGlowSprite : this.waterGlowSprite,
      -0.88,
      -1.72,
      1.76,
      1.66
    );

    // Elastic landing squash / jump stretch + natural velocity forward lean
    const airStretchY = !p.onGround ? Math.max(-0.06, Math.min(0.08, -p.vy * 0.007)) : 0;
    const sx = 1 + fx.squash * 0.65 - airStretchY * 0.42;
    const sy = 1 - fx.squash + airStretchY + runBob;
    // Lean around planted feet without rotating them below the floor.
    ctx.scale(sx, sy);
    ctx.transform(1, 0, -p.vx * .018, 1, 0, 0);
    ctx.scale(dir, 1);

    // Pure elemental Fire & Water palette (zero clothes / zero dark suit — cached gradients!)
    const grads = isFire ? this.fireGrads : this.waterGrads;
    const backLimb = grads.back;
    const bodyFill = grads.body;
    const frontLimb = grads.front;
    const rimColor = isFire ? "rgba(255, 232, 140, 0.78)" : "rgba(202, 249, 255, 0.82)";
    const frontRim = this.mini || this.warm || this.limited ? null : rimColor;

    // Solid perpendicular-normal 2-segment articulated leg (never pinches at bent knees!)
    const drawLeg = (hx, hy, kx, ky, ax, ay, toePitch, fill, rim, rimW) => {
      let tx1 = kx - hx, ty1 = ky - hy;
      const l1 = Math.hypot(tx1, ty1) || 1;
      tx1 /= l1; ty1 /= l1;
      let tx2 = ax - kx, ty2 = ay - ky;
      const l2 = Math.hypot(tx2, ty2) || 1;
      tx2 /= l2; ty2 /= l2;
      // Forward normal (+x when pointing down +y)
      const n1x = ty1, n1y = -tx1;
      const n2x = ty2, n2y = -tx2;
      let knx = n1x + n2x, kny = n1y + n2y;
      const kl = Math.hypot(knx, kny) || 1;
      knx /= kl; kny /= kl;

      const rH = 0.061, rK = 0.046, rA = 0.032;
      const toeY = Math.min(0, ay + toePitch * .075);
      ay = Math.min(ay, 0) - .045;

      ctx.fillStyle = fill;
      ctx.beginPath();
      ctx.moveTo(hx + n1x * rH, hy + n1y * rH);
      ctx.lineTo(kx + knx * rK, ky + kny * rK);
      ctx.lineTo(ax + n2x * rA, ay + n2y * rA);
      ctx.bezierCurveTo(ax + .09, ay - .018, ax + .116, toeY, ax + .068, toeY);
      ctx.quadraticCurveTo(ax - .058, toeY + .005, ax - .04, ay);
      ctx.lineTo(ax - n2x * rA, ay - n2y * rA);
      ctx.lineTo(kx - knx * rK, ky - kny * rK);
      ctx.lineTo(hx - n1x * rH, hy - n1y * rH);
      ctx.closePath();
      ctx.fill();

      // Smooth glowing rim along outer-front edge
      if (!rim) return;
      ctx.strokeStyle = rim;
      ctx.lineWidth = rimW;
      ctx.lineCap = "round";
      ctx.lineJoin = "round";
      ctx.beginPath();
      ctx.moveTo(hx + n1x * rH, hy + n1y * rH);
      ctx.lineTo(kx + knx * rK, ky + kny * rK);
      ctx.lineTo(ax + n2x * rA, ay + n2y * rA);
      ctx.stroke();
    };

    // Counter-phase articulated arm helper (never pinches at elbow!)
    const drawArm = (sx0, sy0, ex, ey, hx0, hy0, fill, rim, rimW, rimSide) => {
      let tx1 = ex - sx0, ty1 = ey - sy0;
      const l1 = Math.hypot(tx1, ty1) || 1;
      tx1 /= l1; ty1 /= l1;
      let tx2 = hx0 - ex, ty2 = hy0 - ey;
      const l2 = Math.hypot(tx2, ty2) || 1;
      tx2 /= l2; ty2 /= l2;
      const n1x = ty1, n1y = -tx1;
      const n2x = ty2, n2y = -tx2;
      let enx = n1x + n2x, eny = n1y + n2y;
      const el = Math.hypot(enx, eny) || 1;
      enx /= el; eny /= el;
      const rS = .049, rE = .039, rW = .033;

      ctx.fillStyle = fill;
      ctx.beginPath();
      ctx.moveTo(sx0 + n1x * rS, sy0 + n1y * rS);
      ctx.lineTo(ex + enx * rE, ey + eny * rE);
      ctx.lineTo(hx0 + n2x * rW, hy0 + n2y * rW);
      ctx.bezierCurveTo(hx0 + n2x * .072 + tx2 * .076, hy0 + n2y * .072 + ty2 * .076,
        hx0 - n2x * .072 + tx2 * .076, hy0 - n2y * .072 + ty2 * .076,
        hx0 - n2x * rW, hy0 - n2y * rW);
      ctx.lineTo(ex - enx * rE, ey - eny * rE);
      ctx.lineTo(sx0 - n1x * rS, sy0 - n1y * rS);
      ctx.closePath();
      ctx.fill();

      if (!rim) return;
      ctx.strokeStyle = rim;
      ctx.lineWidth = rimW;
      ctx.lineCap = "round";
      ctx.lineJoin = "round";
      ctx.beginPath();
      ctx.moveTo(sx0 + n1x * rS * rimSide, sy0 + n1y * rS * rimSide);
      ctx.lineTo(ex + enx * rE * rimSide, ey + eny * rE * rimSide);
      ctx.lineTo(hx0 + n2x * rW * rimSide, hy0 + n2y * rW * rimSide);
      ctx.stroke();
    };

    // Counter-phase arm targets (natural relaxed V-lift when falling, never stiff T-pose!)
    const armSwingF = p.onGround ? -sinF * .205 * speedRatio : .05;
    const armSwingB = p.onGround ? -armSwingF : -.05;

    // 1. Back arm (tucked smoothly into torso shoulder — zero armpit gap)
    const bShX = -0.075;
    const bHandX = p.onGround
      ? -.215 + .16 * speedRatio + armSwingB
      : -0.24 - airFall * 0.04 + armSwingB;
    const bHandY = p.onGround
      ? -0.32 - speedRatio * .075 - Math.abs(armSwingB) * .52
      : -0.44 - airRise * 0.10 - airFall * 0.25;
    const bElbX = (bShX + bHandX) * 0.5 - (p.onGround ? .015 + speedRatio * .055 : .03) + Math.max(0, armSwingB) * 0.10;
    const bElbY = (shY + bHandY) * 0.5 + (airFall > 0 ? 0.055 * airFall : .018 + speedRatio * .042);
    drawArm(bShX, shY + 0.025, bElbX, bElbY, bHandX, bHandY, backLimb, null, 0.012, -1);

    // 2. Back leg (starts inside pelvis so zero gap at any stride angle)
    drawLeg(bHipX, hipY - 0.03, bKneeX, bKneeY, bFootX, bFootY, bToePitch, backLimb, null, 0.012);

    // 3. Front leg (starts inside pelvis + crisp glowing rim)
    drawLeg(fHipX, hipY - 0.03, fKneeX, fKneeY, fFootX, fFootY, fToePitch, frontLimb, frontRim, 0.013);

    // Scale between joints so breathing and landings never separate the torso.
    ctx.drawImage(bodyFill, -.178, neckTopY, .356, (hipY - neckTopY + .052) * 1.075);

    // 5. Front arm (tucked smoothly into torso shoulder — zero armpit gap)
    const fShX = 0.078;
    const fHandX = p.onGround
      ? .225 - .16 * speedRatio + armSwingF
      : 0.245 + airFall * 0.04 + armSwingF;
    const fHandY = p.onGround
      ? -0.31 - speedRatio * .075 - Math.abs(armSwingF) * .52
      : -0.46 - airRise * 0.08 - airFall * 0.24;
    const fElbX = (fShX + fHandX) * 0.5 + (p.onGround ? -.01 - speedRatio * .055 : .03) + Math.max(0, armSwingF) * 0.08;
    const fElbY = (shY + fHandY) * 0.5 + (airFall > 0 ? 0.055 * airFall : .02 + speedRatio * .042);
    drawArm(fShX, shY + 0.025, fElbX, fElbY, fHandX, fHandY, frontLimb, frontRim, 0.014, 1);

    // --- Layer 2: Decoupled Elemental Head (independent inertia, rising stretch, falling flare) ---
    const headAnchorX = fx.headLagX * dir;
    const headAnchorY = -0.72 + idleBreath + Math.max(0, fx.squash) * 0.13 + fx.headLagY;
    const headScaleX = 0.85 * (1 - airRise * 0.055 + airFall * 0.04);
    const headScaleY = 0.85 * (1 + airRise * 0.075 - airFall * 0.04);
    const headTilt = Math.max(-0.09, Math.min(0.09, p.vx * dir * 0.011 + fx.headLagX * dir * 0.85))
      + Math.sin(timeSec * 2.1 + (isFire ? 0 : 1.5)) * 0.016;

    ctx.save();
    ctx.translate(headAnchorX, headAnchorY);
    ctx.rotate(headTilt);
    // Bend the full silhouette around the chin, keeping the crest attached.
    const ripple = this.limited ? 0 : Math.sin(timeSec * (isFire ? 9.8 : 4.1));
    const sway = ripple * (isFire ? .046 : .024) + p.vx * dir * .015;
    const stretch = 1 + ripple * (isFire ? .026 : .014) - fx.wispDragY * .12;
    ctx.transform(headScaleX, 0, sway, headScaleY * stretch, 0, 0);

    // Pre-baked elemental head sprite (192x240, origin at 96,184, s=150 -> chin at 0,0)
    ctx.drawImage(
      isFire ? this.fireHeadSprite : this.waterHeadSprite,
      -0.64,
      -1.2267,
      1.28,
      1.6
    );

    // Expressive glowing oval dot eyes (slight vertical gaze tracking on jump/fall)
    const eyeGazeY = Math.max(-0.025, Math.min(0.028, p.vy * 0.0035));
    const eyeY = -0.19 + eyeGazeY;
    const eyeBackX = -0.06;
    const eyeFrontX = 0.165;
    if (!p.blinking) {
      ctx.drawImage(isFire ? this.fireEyes : this.waterEyes, -.173, eyeY - .1125, .45, .225);
    } else {
      ctx.strokeStyle = isFire ? "#782917" : "#06487a";
      ctx.lineWidth = 0.026;
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(eyeBackX - 0.042, eyeY + 0.005);
      ctx.quadraticCurveTo(eyeBackX, eyeY + 0.022, eyeBackX + 0.042, eyeY + 0.005);
      ctx.moveTo(eyeFrontX - 0.042, eyeY + 0.005);
      ctx.quadraticCurveTo(eyeFrontX, eyeY + 0.022, eyeFrontX + 0.042, eyeY + 0.005);
      ctx.stroke();
    }

    ctx.restore();
    ctx.restore();
  }

  _drawSpeechBubble(ctx, wx, wy, role, bubble, nowMs, scale, left, top, width, height) {
    const age = nowMs - bubble.createdAt;
    const rem = bubble.expiresAt - nowMs;
    const pop = Math.min(1, age / 140);
    const fade = Math.min(1, rem / 320);
    const s = 0.8 + 0.2 * Math.sin(pop * Math.PI * 0.5);
    const label = `${bubble.emoji ? bubble.emoji + " " : ""}${bubble.text}`;
    const isFire = role === "fire";

    ctx.save();
    const inv = 1 / scale;
    ctx.globalAlpha = Math.max(0, fade);
    ctx.translate(wx, wy);
    ctx.scale(inv * s, inv * s);

    ctx.font = "700 12px -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Noto Color Emoji', sans-serif";
    const textW = bubble.width ??= ctx.measureText(label).width;
    const bw = Math.min(width - 8, 176, textW + 20);
    const bh = 26;
    const x = (wx - left) * scale, y = (wy - top) * scale;
    const center = Math.max(bw / 2 + 3, Math.min(width - bw / 2 - 3, x));
    const bottom = Math.max(bh + 3, Math.min(height - 8, y));
    ctx.translate((center - x) / s, (bottom - y) / s);
    const bx = -bw * 0.5;
    const by = -bh;

    roundRectPath(ctx, bx, by, bw, bh, 12);
    ctx.fillStyle = "rgba(15, 23, 42, 0.92)";
    ctx.fill();
    ctx.strokeStyle = isFire ? "rgba(255,107,53,0.85)" : "rgba(44,181,255,0.85)";
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.beginPath();
    ctx.moveTo(-5, 0);
    ctx.lineTo(0, 6);
    ctx.lineTo(5, 0);
    ctx.closePath();
    ctx.fillStyle = "rgba(15, 23, 42, 0.92)";
    ctx.fill();

    ctx.fillStyle = "#f8fafc";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(label, 0, by + bh * 0.5 + 0.5, bw - 10);
    ctx.restore();
  }
}

function roundRectPath(ctx, x, y, w, h, r) {
  const rr = Math.min(r, w * 0.5, h * 0.5);
  ctx.beginPath();
  ctx.moveTo(x + rr, y);
  ctx.arcTo(x + w, y, x + w, y + h, rr);
  ctx.arcTo(x + w, y + h, x, y + h, rr);
  ctx.arcTo(x, y + h, x, y, rr);
  ctx.arcTo(x, y, x + w, y, rr);
  ctx.closePath();
}
