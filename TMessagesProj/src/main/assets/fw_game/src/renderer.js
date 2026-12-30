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
  g.bezierCurveTo(-0.04, -0.77, -0.12, -0.92, -0.22, -1.05);
  g.bezierCurveTo(-0.22, -0.90, -0.29, -0.75, -0.30, -0.59);
  // Delicate left side lick curving smoothly into plump back cheek
  g.bezierCurveTo(-0.35, -0.64, -0.38, -0.69, -0.39, -0.75);
  g.bezierCurveTo(-0.44, -0.60, -0.41, -0.45, -0.35, -0.33);
  g.bezierCurveTo(-0.38, -0.13, -0.25, 0.05, 0.02, 0.06);
  g.closePath();
  g.fill();

  // Inner luminous golden-amber teardrop flame core (soft radial + gentle licks, zero harsh cut)
  const coreGrad = g.createRadialGradient(0.03, -0.13, 0.04, 0.0, -0.28, 0.44);
  coreGrad.addColorStop(0.0, "#fff29c");
  coreGrad.addColorStop(0.45, "rgba(255, 198, 66, 0.90)");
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
  // Graceful concave crescent back swooping down into the wisp base
  g.bezierCurveTo(-0.08, -0.68, -0.16, -0.52, -0.32, -0.40);
  g.bezierCurveTo(-0.40, -0.34, -0.45, -0.31, -0.49, -0.27);
  // Lower back curve tucking smoothly beneath the cheek to chin
  g.bezierCurveTo(-0.41, -0.24, -0.35, -0.19, -0.32, -0.11);
  g.bezierCurveTo(-0.25, 0.01, -0.13, 0.05, 0.01, 0.05);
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

export class GameRenderer {
  constructor(canvas) {
    this.canvas = canvas;
    this.ctx = canvas.getContext("2d", { alpha: false });
    this.terrainCache = null;
    this.cachedLevelNum = -1;
    this.cachedTilePx = 0;
    this.fireGlowSprite = makeGlowSprite("rgba(255, 132, 56, 0.34)", "rgba(255, 92, 36, 0.12)");
    this.waterGlowSprite = makeGlowSprite("rgba(56, 189, 248, 0.34)", "rgba(14, 165, 233, 0.12)");
    this.fireFloorSprite = makeFloorGlowSprite("rgba(255, 178, 76, 0.40)", "rgba(244, 102, 42, 0.15)");
    this.waterFloorSprite = makeFloorGlowSprite("rgba(104, 230, 255, 0.40)", "rgba(32, 168, 228, 0.15)");
    this.fireHeadSprite = makeFireHeadSprite();
    this.waterHeadSprite = makeWaterHeadSprite();
    this.charFx = {
      fire: { prevOnGround: true, prevVy: 0, squash: 0 },
      water: { prevOnGround: true, prevVy: 0, squash: 0 },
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
      this.setZoom(1.75, true);
      return { zoom: 1.75, label: "1.7×" };
    }
    if (this.cam.targetZoom < 2.05) {
      this.setZoom(2.4, true);
      return { zoom: 2.4, label: "2.4×" };
    }
    this.setZoom(1.0, true);
    return { zoom: 1.0, label: "1×" };
  }

  panByScreenPixels(dxPx, dyPx) {
    if (this.cam.zoom <= 1.02) return;
    const scale = this.view.baseScale * this.cam.zoom;
    this.cam.manualPanX -= dxPx / scale;
    this.cam.manualPanY -= dyPx / scale;
  }

  resetCamera(world) {
    this.cam.manualPanX = 0;
    this.cam.manualPanY = 0;
    if (world) {
      this.cam.x = world.w * 0.5;
      this.cam.y = world.h * 0.5;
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
    const dpr = Math.min(window.devicePixelRatio || 1, this.limited ? 1 : 1.5, Math.sqrt((this.limited ? 400000 : 720000) / (vw * vh)));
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
    const padTop = safe.top + (vw <= 455 ? 120 : vw <= 540 ? 88 : isLandscape ? 44 : 84);
    const padBottom = safe.bottom + (isLandscape ? 8 : 112);
    const padLeft = safe.left + (isLandscape ? 16 : 8);
    const padRight = safe.right + (isLandscape ? 16 : 8);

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
    const n = Math.min(count, 14);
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
      g.fillStyle = "rgba(71, 85, 105, 0.35)";
      g.fillRect((h.x - 0.12) * s, (h.y - 0.5) * s, 0.24 * s, 1.1 * s);
    }

    for (const b of world.blocks) {
      const bx = (b.x - b.w * 0.5) * s;
      const by = (b.y - b.h * 0.5) * s;
      const bw = b.w * s;
      const bh = b.h * s;

      const grad = g.createLinearGradient(bx, by, bx, by + bh);
      grad.addColorStop(0, "#4b5565");
      grad.addColorStop(1, "#2f3644");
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
      this.cam.manualPanX += clampedX - targetX;
      this.cam.manualPanY += clampedY - targetY;
      targetX = clampedX;
      targetY = clampedY;
    } else {
      this.cam.manualPanX = 0;
      this.cam.manualPanY = 0;
    }

    const ck = 1 - Math.exp(-8 * dt);
    this.cam.x += (targetX - this.cam.x) * ck;
    this.cam.y += (targetY - this.cam.y) * ck;

    const desiredTilePx = Math.max(8, Math.min(44, Math.ceil(baseScale * Math.max(1, this.cam.targetZoom) * dpr)));
    if (
      !this.terrainCache ||
      this.cachedLevelNum !== world.level.n ||
      this.cachedTilePx === 0 ||
      Math.abs(this.cachedTilePx - desiredTilePx) >= 8
    ) {
      this._buildTerrainCache(world, desiredTilePx);
    }

    ctx.save();
    ctx.scale(dpr, dpr);



    const offX = viewCenterX - this.cam.x * scale;
    const offY = viewCenterY - this.cam.y * scale;
    const fieldW = world.w * scale;
    const fieldH = world.h * scale;
    const clipX = Math.max(padLeft, offX);
    const clipY = Math.max(padTop, offY);
    const clipW = Math.max(0, Math.min(padLeft + availW, offX + fieldW) - clipX);
    const clipH = Math.max(0, Math.min(padTop + availH, offY + fieldH) - clipY);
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
    for (let i = 0; i < this.motes.length; i++) {
      const m = this.motes[i];
      m.y += m.vy * dt;
      if (m.y < 0) {
        m.y = world.h;
        m.x = Math.random() * world.w;
      }
      ctx.fillStyle = `rgba(255,244,214,${m.a})`;
      ctx.fillRect(m.x, m.y, m.s, m.s);
    }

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
      const wave = Math.sin(timeSec * 4.2 + f.x * 1.3) * 0.055;
      ctx.fillStyle = col.body;
      ctx.fillRect(f.x - 0.5, f.y - 0.18 + wave, 1.02, 0.72);
      ctx.fillStyle = col.top;
      ctx.fillRect(f.x - 0.5, f.y - 0.22 + wave, 1.02, 0.14);
      ctx.fillStyle = col.glow;
      ctx.fillRect(f.x - 0.5, f.y - 0.48 + wave, 1.02, 0.3);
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

    // Diamonds
    for (let i = 0; i < world.diamonds.length; i++) {
      const dm = world.diamonds[i];
      if (dm.collected) continue;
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
      ctx.strokeStyle = isFire ? "#ffd180" : "#b3e5fc";
      ctx.lineWidth = 0.06;
      ctx.stroke();
      ctx.restore();
    }

    // Players
    const order = meta.myRole === "fire" ? ["water", "fire"] : ["fire", "water"];
    for (const role of order) {
      const p = world.players[role];
      const isMe = role === meta.myRole;
      const alpha = !isMe && !meta.partnerOnline ? 0.38 : 1;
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
        this._drawSpeechBubble(ctx, p.x, p.y - 1.55, role, b, nowMs, scale);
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
    const pulse = active ? 0.25 + 0.14 * Math.sin(timeSec * 7) : 0.1;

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
    if (p.dead) return;
    const isFire = p.role === "fire";
    const safeDt = Math.max(0, Math.min(0.05, dt || 0.016));
    const speedRatio = Math.min(1, Math.abs(p.vx) / 5.5);
    const runPhase = p.anim;
    const footY = p.h * 0.5; // +0.53 (exact bottom of hitbox)

    // Landing elastic squash & stretch (decays smoothly, zero per-frame alloc)
    const fx = this.charFx[p.role];
    if (!fx.prevOnGround && p.onGround && fx.prevVy > 2.0) {
      fx.squash = Math.min(0.22, fx.prevVy * 0.016);
    }
    fx.prevOnGround = p.onGround;
    fx.prevVy = p.vy;
    fx.squash *= Math.exp(-15 * safeDt);
    if (fx.squash < 0.002) fx.squash = 0;

    const idleBreath = p.onGround && speedRatio < 0.08
      ? Math.sin(timeSec * 3.0 + (isFire ? 0 : 1.7)) * 0.016
      : 0;
    const runBob = p.onGround ? Math.abs(Math.sin(runPhase)) * 0.048 * speedRatio : 0;

    ctx.save();
    ctx.globalAlpha = alpha;
    // Anchor at feet so squash/tilt/lean never clips or floats off terrain
    ctx.translate(p.x, p.y + footY);

    // Mirror direction (+x local = facing front) and gait kinematics
    const dir = p.dir < 0 ? -1 : 1;
    const sSin = Math.sin(runPhase);
    const sCos = Math.cos(runPhase);
    const runSwing = p.onGround ? sSin * speedRatio : 0.45;
    const liftFront = p.onGround ? Math.max(0, sCos) * 0.075 * speedRatio : 0.04;
    const liftBack = p.onGround ? Math.max(0, -sCos) * 0.075 * speedRatio : 0.09;
    const bFootX = -0.14 - runSwing * 0.14;
    const bFootY = -liftBack;
    const fFootX = 0.13 + runSwing * 0.15;
    const fFootY = -liftFront;

    // Pre-baked glowing elemental floor ring + dynamic foot-anchored contact shadows (flat on ground)
    if (p.onGround) {
      ctx.drawImage(
        isFire ? this.fireFloorSprite : this.waterFloorSprite,
        -0.72,
        -0.21,
        1.44,
        0.46
      );
      const bShAlpha = Math.max(0, 1 - liftBack / 0.085) * 0.42;
      const fShAlpha = Math.max(0, 1 - liftFront / 0.085) * 0.42;
      ctx.fillStyle = isFire ? "#120a08" : "#06101a";
      if (bShAlpha > 0.01) {
        ctx.globalAlpha = alpha * bShAlpha;
        ctx.beginPath();
        ctx.ellipse((bFootX - 0.015) * dir, -0.01, 0.072, 0.024, 0, 0, Math.PI * 2);
        ctx.fill();
      }
      if (fShAlpha > 0.01) {
        ctx.globalAlpha = alpha * fShAlpha;
        ctx.beginPath();
        ctx.ellipse((fFootX + 0.015) * dir, -0.01, 0.072, 0.024, 0, 0, Math.PI * 2);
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

    // Apply elastic jump stretch / landing squash + subtle velocity lean
    const airStretchY = !p.onGround ? Math.max(-0.08, Math.min(0.10, -p.vy * 0.008)) : 0;
    const sx = 1 + fx.squash * 0.72 - airStretchY * 0.45;
    const sy = 1 - fx.squash + airStretchY;
    ctx.translate(0, -runBob);
    ctx.scale(sx, sy);
    ctx.rotate(Math.max(-0.11, Math.min(0.11, p.vx * 0.016)));

    // Mirror horizontally so all asymmetry faces the direction of movement (+x local = front)
    ctx.scale(dir, 1);

    // Minimalist dark silhouette palette matching reference (NO scarf / NO clothing)
    const backLimb = isFire ? "#130d11" : "#08121f";
    const bodyFill = isFire ? "#1b1418" : "#0e1c2f";
    const frontLimb = isFire ? "#22181d" : "#112238";
    const rimColor = isFire ? "rgba(255, 160, 74, 0.68)" : "rgba(96, 224, 255, 0.68)";
    const rimSoft = isFire ? "rgba(255, 134, 52, 0.34)" : "rgba(64, 200, 248, 0.34)";

    const hipY = -0.33 + idleBreath * 0.35;
    const waistY = -0.45 + idleBreath * 0.55;
    const shY = -0.62 + idleBreath * 0.85;
    const neckTopY = -0.76 + idleBreath;

    // 1. Back arm (slim curved Bezier silhouette flowing smoothly outward from rounded shoulder)
    const bHandX = -0.23 - runSwing * 0.14;
    const bHandY = p.onGround ? -0.32 - Math.abs(runSwing) * 0.04 : -0.46;
    const bElbX = -0.175 - runSwing * 0.06;
    const bElbY = (shY + bHandY) * 0.48;
    ctx.fillStyle = backLimb;
    ctx.beginPath();
    ctx.moveTo(-0.075, shY + 0.02);
    ctx.quadraticCurveTo(bElbX + 0.025, bElbY, bHandX + 0.016, bHandY);
    ctx.quadraticCurveTo(bHandX - 0.010, bHandY + 0.024, bHandX - 0.020, bHandY - 0.01);
    ctx.quadraticCurveTo(bElbX - 0.042, bElbY, -0.125, shY + 0.02);
    ctx.closePath();
    ctx.fill();
    ctx.strokeStyle = rimSoft;
    ctx.lineWidth = 0.012;
    ctx.lineCap = "round";
    ctx.beginPath();
    ctx.moveTo(-0.122, shY + 0.018);
    ctx.quadraticCurveTo(bElbX - 0.040, bElbY, bHandX - 0.018, bHandY - 0.012);
    ctx.stroke();

    // 2. Back leg (tapered thigh -> slim ankle -> dainty outward foot anchored at y = 0)
    ctx.fillStyle = backLimb;
    ctx.beginPath();
    ctx.moveTo(-0.01, hipY);
    ctx.quadraticCurveTo(-0.048 - runSwing * 0.05, hipY * 0.45, bFootX + 0.016, bFootY - 0.035);
    ctx.quadraticCurveTo(bFootX + 0.016, bFootY - 0.008, bFootX - 0.036, bFootY);
    ctx.quadraticCurveTo(bFootX - 0.048, bFootY - 0.008, bFootX - 0.02, bFootY - 0.03);
    ctx.quadraticCurveTo(-0.11 - runSwing * 0.06, hipY * 0.48, -0.112, hipY - 0.03);
    ctx.closePath();
    ctx.fill();
    // Subtle back-edge rim highlight on back leg
    ctx.strokeStyle = rimSoft;
    ctx.lineWidth = 0.012;
    ctx.beginPath();
    ctx.moveTo(-0.112, hipY - 0.015);
    ctx.quadraticCurveTo(-0.108 - runSwing * 0.055, hipY * 0.5, bFootX - 0.018, bFootY - 0.032);
    ctx.stroke();

    // 3. Front leg (slightly brighter silhouette + crisp glowing front rim)
    ctx.fillStyle = frontLimb;
    ctx.beginPath();
    ctx.moveTo(0.01, hipY);
    ctx.quadraticCurveTo(0.048 + runSwing * 0.05, hipY * 0.45, fFootX - 0.016, fFootY - 0.035);
    ctx.quadraticCurveTo(fFootX - 0.016, fFootY - 0.008, fFootX + 0.038, fFootY);
    ctx.quadraticCurveTo(fFootX + 0.052, fFootY - 0.008, fFootX + 0.022, fFootY - 0.032);
    ctx.quadraticCurveTo(0.114 + runSwing * 0.06, hipY * 0.48, 0.115, hipY - 0.03);
    ctx.closePath();
    ctx.fill();
    // Crisp glowing rim highlight along front leg
    ctx.strokeStyle = rimColor;
    ctx.lineWidth = 0.013;
    ctx.beginPath();
    ctx.moveTo(0.112, hipY - 0.015);
    ctx.quadraticCurveTo(0.112 + runSwing * 0.058, hipY * 0.5, fFootX + 0.02, fFootY - 0.034);
    ctx.stroke();

    // 4. Sleek continuous torso + bare neck (NO scarf, NO collar, NO clothes!)
    ctx.save();
    ctx.fillStyle = bodyFill;
    ctx.beginPath();
    ctx.moveTo(-0.112, hipY - 0.025);
    ctx.bezierCurveTo(-0.122, waistY + 0.02, -0.098, waistY - 0.04, -0.122, shY + 0.03);
    ctx.quadraticCurveTo(-0.108, shY - 0.02, -0.048, shY - 0.025);
    // Clean bare neck tapering smoothly up behind head chin
    ctx.lineTo(-0.040, neckTopY);
    ctx.lineTo(0.044, neckTopY);
    ctx.lineTo(0.052, shY - 0.025);
    ctx.quadraticCurveTo(0.112, shY - 0.02, 0.126, shY + 0.03);
    ctx.bezierCurveTo(0.102, waistY - 0.04, 0.124, waistY + 0.02, 0.115, hipY - 0.025);
    ctx.quadraticCurveTo(0.0, hipY - 0.052, -0.112, hipY - 0.025);
    ctx.closePath();
    ctx.fill();

    // Soft ambient bounce light from glowing head clipped strictly inside bare neck & chest (zero neckline edge)
    ctx.clip();
    ctx.drawImage(
      isFire ? this.fireGlowSprite : this.waterGlowSprite,
      -0.16,
      neckTopY - 0.14,
      0.34,
      0.36
    );
    ctx.restore();

    // Subtle rim highlight along shoulders only (arm carries the crisp outer edge cleanly)
    ctx.strokeStyle = rimColor;
    ctx.lineWidth = 0.014;
    ctx.beginPath();
    ctx.moveTo(0.048, shY - 0.024);
    ctx.quadraticCurveTo(0.112, shY - 0.02, 0.125, shY + 0.022);
    ctx.stroke();

    ctx.strokeStyle = rimSoft;
    ctx.lineWidth = 0.012;
    ctx.beginPath();
    ctx.moveTo(-0.046, shY - 0.024);
    ctx.quadraticCurveTo(-0.108, shY - 0.02, -0.122, shY + 0.022);
    ctx.stroke();

    // 5. Front arm (graceful slim tapered Bezier limb flowing smoothly outward + crisp glowing rim)
    const fHandX = 0.235 + runSwing * 0.15;
    const fHandY = p.onGround ? -0.31 - Math.abs(runSwing) * 0.05 : -0.49;
    const fElbX = 0.18 + runSwing * 0.06;
    const fElbY = (shY + fHandY) * 0.48;
    ctx.fillStyle = frontLimb;
    ctx.beginPath();
    ctx.moveTo(0.075, shY + 0.018);
    ctx.quadraticCurveTo(fElbX - 0.025, fElbY, fHandX - 0.016, fHandY);
    ctx.quadraticCurveTo(fHandX + 0.010, fHandY + 0.024, fHandX + 0.020, fHandY - 0.01);
    ctx.quadraticCurveTo(fElbX + 0.044, fElbY, 0.125, shY + 0.02);
    ctx.closePath();
    ctx.fill();
    ctx.strokeStyle = rimColor;
    ctx.lineWidth = 0.014;
    ctx.beginPath();
    ctx.moveTo(0.122, shY + 0.018);
    ctx.quadraticCurveTo(fElbX + 0.042, fElbY, fHandX + 0.018, fHandY - 0.012);
    ctx.stroke();

    // 6. Head transform (sits seamlessly atop bare neck, subtle breathing + lean)
    const headAnchorY = -0.71 + idleBreath;
    const headScale = 0.85;
    const headTilt = Math.max(-0.07, Math.min(0.07, p.vx * dir * 0.012)) + Math.sin(timeSec * 2.2 + (isFire ? 0 : 1.5)) * 0.018;

    ctx.save();
    ctx.translate(0, headAnchorY);
    ctx.rotate(headTilt);
    ctx.scale(headScale, headScale);

    // Lightweight animated secondary elemental motion (zero gradients/blur)
    if (isFire) {
      // Gentle swaying warm flame-tip sheen tucked smoothly behind the silky S-curve tip
      const fSway = Math.sin(timeSec * 5.0) * 0.032 - p.vx * dir * 0.010;
      ctx.fillStyle = "rgba(218, 56, 52, 0.42)";
      ctx.beginPath();
      ctx.moveTo(-0.07, -0.66);
      ctx.quadraticCurveTo(-0.15 + fSway * 0.5, -0.88, -0.21 + fSway, -1.03);
      ctx.quadraticCurveTo(-0.22 + fSway * 0.45, -0.84, -0.25, -0.62);
      ctx.closePath();
      ctx.fill();
    } else {
      // Dreamy translucent aqua vapor ribbon flowing smoothly out of the droplet back in an S-wave
      const w1 = Math.sin(timeSec * 4.0) * 0.048;
      const w2 = Math.sin(timeSec * 4.0 - 1.4) * 0.068;
      const vxDrag = Math.min(0.26, Math.max(-0.10, p.vx * dir * 0.032));
      ctx.fillStyle = "rgba(74, 212, 248, 0.36)";
      ctx.beginPath();
      ctx.moveTo(-0.20, -0.37);
      ctx.bezierCurveTo(-0.46 - vxDrag * 0.25, -0.44 + w1, -0.62 - vxDrag * 0.55, -0.14 + w2, -0.90 - vxDrag, -0.32 + w1 * 0.7);
      ctx.bezierCurveTo(-0.68 - vxDrag * 0.5, -0.06 + w2, -0.48 - vxDrag * 0.25, -0.30 + w1, -0.22, -0.15);
      ctx.closePath();
      ctx.fill();
      ctx.strokeStyle = "rgba(182, 246, 255, 0.38)";
      ctx.lineWidth = 0.015;
      ctx.lineCap = "round";
      ctx.beginPath();
      ctx.moveTo(-0.30, -0.33);
      ctx.bezierCurveTo(-0.50 - vxDrag * 0.25, -0.39 + w1, -0.64 - vxDrag * 0.55, -0.11 + w2, -0.86 - vxDrag * 0.9, -0.28 + w1 * 0.65);
      ctx.stroke();
    }

    // Pre-baked elemental head sprite (192x240, origin at 96,184, s=150 -> mapped directly to chin 0,0)
    ctx.drawImage(
      isFire ? this.fireHeadSprite : this.waterHeadSprite,
      -0.64,
      -1.2267,
      1.28,
      1.6
    );

    // Expressive glowing oval dot eyes (soft outer halo + crisp bright core, zero shadowBlur)
    const eyeY = -0.19;
    const eyeBackX = -0.06;
    const eyeFrontX = 0.165;
    if (!p.blinking) {
      // Soft ambient glow halo
      ctx.fillStyle = isFire ? "rgba(255, 246, 178, 0.44)" : "rgba(176, 244, 255, 0.46)";
      ctx.beginPath();
      ctx.ellipse(eyeBackX, eyeY, 0.056, 0.079, 0, 0, Math.PI * 2);
      ctx.ellipse(eyeFrontX, eyeY, 0.056, 0.079, 0, 0, Math.PI * 2);
      ctx.fill();

      // Luminous core oval
      ctx.fillStyle = isFire ? "#fffce6" : "#f4feff";
      ctx.beginPath();
      ctx.ellipse(eyeBackX, eyeY, 0.036, 0.055, 0, 0, Math.PI * 2);
      ctx.ellipse(eyeFrontX, eyeY, 0.036, 0.055, 0, 0, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.strokeStyle = isFire ? "#fff8d6" : "#e8fdff";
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

  _drawSpeechBubble(ctx, wx, wy, role, bubble, nowMs, scale) {
    const age = nowMs - bubble.createdAt;
    const rem = bubble.expiresAt - nowMs;
    const pop = Math.min(1, age / 140);
    const fade = Math.min(1, rem / 320);
    const s = 0.8 + 0.2 * Math.sin(pop * Math.PI * 0.5);
    const label = `${bubble.emoji ? bubble.emoji + " " : ""}${bubble.text}`;
    const isFire = role === "fire";

    ctx.save();
    const inv = 1 / Math.max(8, scale);
    ctx.globalAlpha = Math.max(0, fade);
    ctx.translate(wx, wy);
    ctx.scale(inv * s, inv * s);

    ctx.font = "700 12px -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Noto Color Emoji', sans-serif";
    const textW = ctx.measureText(label).width;
    const bw = Math.min(176, textW + 20);
    const bh = 26;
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
