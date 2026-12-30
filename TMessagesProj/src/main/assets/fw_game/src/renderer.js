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

function safeShortName(label) {
  if (!label) return "";
  const first = String(label).trim().split(/\s+/)[0] || "";
  // Slice by Unicode code points (never mid-surrogate pair)
  const chars = Array.from(first);
  return chars.length > 11 ? `${chars.slice(0, 10).join("")}…` : chars.join("");
}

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

export class GameRenderer {
  constructor(canvas) {
    this.canvas = canvas;
    this.ctx = canvas.getContext("2d", { alpha: false });
    this.terrainCache = null;
    this.cachedLevelNum = -1;
    this.cachedTilePx = 0;
    this.fireGlowSprite = makeGlowSprite("rgba(255, 132, 56, 0.34)", "rgba(255, 92, 36, 0.12)");
    this.waterGlowSprite = makeGlowSprite("rgba(56, 189, 248, 0.34)", "rgba(14, 165, 233, 0.12)");
    this.particles = [];
    this.motes = Array.from({ length: 14 }, () => ({
      x: Math.random() * 32,
      y: Math.random() * 32,
      s: 0.08 + Math.random() * 0.09,
      vy: -0.22 - Math.random() * 0.32,
      a: 0.1 + Math.random() * 0.18,
    }));
    this.bubbles = { fire: null, water: null };
    this.nameCache = new Map();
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
      const label = isMe ? meta.myName : meta.peerName;
      const alpha = !isMe && !meta.partnerOnline ? 0.38 : 1;
      this._drawCharacter(ctx, p, label, timeSec, alpha, scale);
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

  _drawCharacter(ctx, p, label, timeSec, alpha, scale) {
    if (p.dead) return;
    const isFire = p.role === "fire";
    const speedRatio = Math.min(1, Math.abs(p.vx) / 5.5);
    const runPhase = p.anim;
    const bob = p.onGround ? Math.abs(Math.sin(runPhase)) * 0.055 * speedRatio : 0;
    const footY = p.h * 0.5; // +0.53 (exact bottom of hitbox)

    ctx.save();
    ctx.globalAlpha = alpha;
    // Anchor at feet so tilt/squash never clips into the ground
    ctx.translate(p.x, p.y + footY);

    // Subtle ground contact shadow
    if (p.onGround) {
      ctx.fillStyle = "rgba(0, 0, 0, 0.32)";
      ctx.beginPath();
      ctx.ellipse(0, -0.02, 0.34, 0.07, 0, 0, Math.PI * 2);
      ctx.fill();
    }

    // Soft radial aura (pre-baked sprite, zero gradient cost)
    ctx.drawImage(
      isFire ? this.fireGlowSprite : this.waterGlowSprite,
      -0.95,
      -1.45,
      1.9,
      1.7
    );

    // Subtle jump stretch / lean
    const airStretchY = !p.onGround ? Math.max(-0.07, Math.min(0.08, -p.vy * 0.007)) : 0;
    const sx = 1 - airStretchY * 0.5;
    const sy = 1 + airStretchY;
    ctx.translate(0, -bob);
    ctx.scale(sx, sy);
    ctx.rotate(Math.max(-0.11, Math.min(0.11, p.vx * 0.015)));

    const bodyDark = isFire ? "#c81e32" : "#0284c7";
    const bodyMain = isFire ? "#ef4444" : "#0ea5e9";
    const headMain = isFire ? "#ff7a29" : "#38bdf8";
    const accentHi = isFire ? "#fde047" : "#bae6fd";

    const stride = p.onGround
      ? Math.sin(runPhase) * 0.15 * speedRatio
      : p.dir * 0.09;
    const liftL = p.onGround ? Math.max(0, Math.sin(runPhase)) * 0.08 * speedRatio : 0.06;
    const liftR = p.onGround ? Math.max(0, -Math.sin(runPhase)) * 0.08 * speedRatio : 0.02;

    // Back arm
    ctx.strokeStyle = bodyDark;
    ctx.lineWidth = 0.11;
    ctx.lineCap = "round";
    ctx.beginPath();
    ctx.moveTo(-0.14 * p.dir, -0.52);
    ctx.lineTo(-0.27 * p.dir - stride * 0.6, !p.onGround ? -0.68 : -0.34);
    ctx.stroke();

    // Legs (rounded capsules ending cleanly at y = 0)
    ctx.strokeStyle = bodyDark;
    ctx.lineWidth = 0.135;
    ctx.beginPath();
    ctx.moveTo(-0.11, -0.32);
    ctx.lineTo(-0.13 + stride, -0.06 - liftL);
    ctx.stroke();

    ctx.strokeStyle = bodyMain;
    ctx.beginPath();
    ctx.moveTo(0.11, -0.32);
    ctx.lineTo(0.13 - stride, -0.06 - liftR);
    ctx.stroke();

    // Sleek tapered torso
    ctx.fillStyle = bodyMain;
    ctx.beginPath();
    if (isFire) {
      ctx.moveTo(-0.22, -0.6);
      ctx.lineTo(0.22, -0.6);
      ctx.quadraticCurveTo(0.24, -0.36, 0.17, -0.26);
      ctx.lineTo(-0.17, -0.26);
      ctx.quadraticCurveTo(-0.24, -0.36, -0.22, -0.6);
    } else {
      // Slightly flared water tunic silhouette
      ctx.moveTo(-0.18, -0.6);
      ctx.lineTo(0.18, -0.6);
      ctx.quadraticCurveTo(0.25, -0.34, 0.23, -0.25);
      ctx.lineTo(-0.23, -0.25);
      ctx.quadraticCurveTo(-0.25, -0.34, -0.18, -0.6);
    }
    ctx.closePath();
    ctx.fill();

    // Subtle chest highlight
    ctx.fillStyle = isFire ? "rgba(255, 209, 102, 0.28)" : "rgba(186, 230, 253, 0.3)";
    ctx.beginPath();
    ctx.ellipse(p.dir * 0.04, -0.45, 0.09, 0.11, 0, 0, Math.PI * 2);
    ctx.fill();

    // Front arm
    ctx.strokeStyle = headMain;
    ctx.lineWidth = 0.11;
    ctx.beginPath();
    ctx.moveTo(0.14 * p.dir, -0.52);
    ctx.lineTo(0.28 * p.dir + stride * 0.6, !p.onGround ? -0.72 : -0.34);
    ctx.stroke();

    // Animated elemental hair / crest behind & atop head
    const sway = Math.sin(timeSec * 10 + (isFire ? 0 : 1.7)) * 0.065 - p.vx * 0.014;
    if (isFire) {
      // Outer crimson-orange 3-tongue flame crest
      ctx.fillStyle = "#ff5a1f";
      ctx.beginPath();
      ctx.moveTo(-0.28, -0.84);
      ctx.quadraticCurveTo(-0.32 + sway, -1.24, -0.12 + sway * 0.8, -1.16);
      ctx.quadraticCurveTo(0.0 + sway * 1.2, -1.44, 0.12 + sway * 0.7, -1.15);
      ctx.quadraticCurveTo(0.32 + sway * 0.6, -1.24, 0.28, -0.84);
      ctx.closePath();
      ctx.fill();

      // Inner bright golden flame tongue
      ctx.fillStyle = accentHi;
      ctx.beginPath();
      ctx.moveTo(-0.15, -0.9);
      ctx.quadraticCurveTo(-0.04 + sway, -1.28, 0.03 + sway, -1.22);
      ctx.quadraticCurveTo(0.14 + sway * 0.7, -1.12, 0.15, -0.9);
      ctx.closePath();
      ctx.fill();
    } else {
      // Flowing water-droplet crest + side wave ponytail
      ctx.fillStyle = "#0ea5e9";
      ctx.beginPath();
      ctx.moveTo(-0.28, -0.84);
      ctx.quadraticCurveTo(-0.24 + sway * 0.6, -1.2, -0.02 + sway, -1.36);
      ctx.quadraticCurveTo(0.24 + sway * 0.5, -1.18, 0.28, -0.84);
      ctx.closePath();
      ctx.fill();

      // Trailing water droplet ponytail
      const tailX = -p.dir * 0.34 + sway * 0.8;
      ctx.beginPath();
      ctx.moveTo(-p.dir * 0.2, -0.86);
      ctx.quadraticCurveTo(tailX * 1.25, -0.96, tailX, -0.66);
      ctx.quadraticCurveTo(-p.dir * 0.22, -0.7, -p.dir * 0.18, -0.82);
      ctx.fill();

      // Glossy aqua sheen
      ctx.fillStyle = accentHi;
      ctx.beginPath();
      ctx.ellipse(-0.04 + sway * 0.4, -1.12, 0.06, 0.11, -0.25, 0, Math.PI * 2);
      ctx.fill();
    }

    // Head
    ctx.fillStyle = headMain;
    ctx.beginPath();
    ctx.arc(0, -0.82, 0.29, 0, Math.PI * 2);
    ctx.fill();

    // Expressive eyes (looking in movement direction)
    const ex = p.dir * 0.075;
    const ey = -0.83;
    if (!p.blinking) {
      ctx.fillStyle = "#ffffff";
      ctx.beginPath();
      ctx.ellipse(-0.095 + ex, ey, 0.072, 0.088, 0, 0, Math.PI * 2);
      ctx.ellipse(0.095 + ex, ey, 0.072, 0.088, 0, 0, Math.PI * 2);
      ctx.fill();

      ctx.fillStyle = "#0f172a";
      ctx.beginPath();
      ctx.arc(-0.08 + ex + p.dir * 0.02, ey + 0.005, 0.04, 0, Math.PI * 2);
      ctx.arc(0.11 + ex + p.dir * 0.02, ey + 0.005, 0.04, 0, Math.PI * 2);
      ctx.fill();

      // Tiny specular eye glint
      ctx.fillStyle = "#ffffff";
      ctx.beginPath();
      ctx.arc(-0.095 + ex + p.dir * 0.02, ey - 0.02, 0.016, 0, Math.PI * 2);
      ctx.arc(0.095 + ex + p.dir * 0.02, ey - 0.02, 0.016, 0, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.strokeStyle = "#0f172a";
      ctx.lineWidth = 0.045;
      ctx.beginPath();
      ctx.moveTo(-0.15 + ex, ey);
      ctx.lineTo(-0.04 + ex, ey);
      ctx.moveTo(0.04 + ex, ey);
      ctx.lineTo(0.15 + ex, ey);
      ctx.stroke();
    }

    ctx.restore();

    // Pre-cached screen-space Unicode name tag (zero per-frame text rasterization!)
    const short = safeShortName(label);
    if (short) {
      const sprite = this._getNameSprite(short, isFire);
      const inv = 1 / Math.max(8, scale);
      const sw = sprite.logicalW * inv;
      const sh = sprite.logicalH * inv;
      ctx.save();
      ctx.globalAlpha = alpha;
      ctx.drawImage(sprite.canvas, p.x - sw * 0.5, p.y - 1.02 - sh, sw, sh);
      ctx.restore();
    }
  }

  _getNameSprite(text, isFire) {
    const key = `${isFire ? "f" : "w"}:${text}`;
    let entry = this.nameCache.get(key);
    if (entry) return entry;
    if (this.nameCache.size > 16) this.nameCache.clear();

    const dpr = Math.min(window.devicePixelRatio || 1, 1.5);
    const font = "600 11px -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Noto Color Emoji', sans-serif";
    const tmp = document.createElement("canvas");
    const tg = tmp.getContext("2d");
    tg.font = font;
    const logicalW = Math.ceil(Math.min(130, tg.measureText(text).width + 10));
    const logicalH = 16;
    tmp.width = Math.max(2, Math.ceil(logicalW * dpr));
    tmp.height = Math.max(2, Math.ceil(logicalH * dpr));
    tg.scale(dpr, dpr);
    tg.font = font;
    tg.textAlign = "center";
    tg.textBaseline = "bottom";
    tg.lineWidth = 3;
    tg.lineJoin = "round";
    tg.strokeStyle = "rgba(8, 12, 20, 0.86)";
    tg.strokeText(text, logicalW * 0.5, logicalH - 2);
    tg.fillStyle = isFire ? "#fed7aa" : "#bae6fd";
    tg.fillText(text, logicalW * 0.5, logicalH - 2);

    entry = { canvas: tmp, logicalW, logicalH };
    this.nameCache.set(key, entry);
    return entry;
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
