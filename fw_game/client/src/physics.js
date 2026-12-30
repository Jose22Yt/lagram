/**
 * Deterministic fixed-timestep 2D platformer physics for Fire & Water.
 * Coordinates are in level grid units: X in [0..32] right, Y in [0..32] down.
 */

export const GRAVITY = 28.0;
export const MAX_FALL = 16.5;
export const MOVE_SPEED = 6.6;
export const JUMP_SPEED = 11.4;
export const PLAYER_W = 0.72;
export const PLAYER_H = 1.06;
export const BOX_SIZE = 0.94;
export const BALL_SIZE = 0.92;
export const COYOTE_TIME = 0.11;
export const JUMP_BUFFER = 0.12;
export const DOOR_SPEED = 3.2;

export function createWorld(level) {
  const blocks = level.blocks.map(([x, y, w, h, variant]) => ({ x, y, w, h, variant }));
  const slopes = level.slopes.map((s) => ({
    x: s.x,
    y: s.y,
    w: s.w,
    h: s.h,
    rz: s.rz,
    // Convert local vertices to world space once
    verts: s.pts.map(([dx, dy]) => [s.x + dx, s.y + dy]),
  }));

  // Precompute bbox for fast slope culling
  for (const sl of slopes) {
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (const [vx, vy] of sl.verts) {
      if (vx < minX) minX = vx;
      if (vy < minY) minY = vy;
      if (vx > maxX) maxX = vx;
      if (vy > maxY) maxY = vy;
    }
    sl.minX = minX;
    sl.minY = minY;
    sl.maxX = maxX;
    sl.maxY = maxY;
    // Detect upward-facing walkable hypotenuse (two endpoints spanning left-to-right near top/bottom)
    const sorted = [...sl.verts].sort((a, b) => a[0] - b[0]);
    const thirdY = (sl.verts[0][1] + sl.verts[1][1] + sl.verts[2][1]) / 3;
    // If centroid is below line connecting left-most & right-most top vertices, it's a floor ramp!
    sl.isFloorRamp = false;
    const minXs = sl.verts.filter((v) => Math.abs(v[0] - minX) < 0.05);
    const maxXs = sl.verts.filter((v) => Math.abs(v[0] - maxX) < 0.05);
    if (minXs.length >= 1 && maxXs.length >= 1) {
      const topL = minXs.reduce((a, b) => (a[1] < b[1] ? a : b));
      const topR = maxXs.reduce((a, b) => (a[1] < b[1] ? a : b));
      const midY = (topL[1] + topR[1]) / 2;
      if (midY <= thirdY + 0.05 && Math.abs(topL[1] - topR[1]) > 0.2) {
        sl.isFloorRamp = true;
        sl.rampL = topL;
        sl.rampR = topR;
      }
    }
  }

  const doors = level.doors.map((d) => ({
    id: d.id,
    c: d.c,
    w: d.w,
    h: d.h,
    px: d.px,
    py: d.py,
    ax: d.ax,
    ay: d.ay,
    x: d.px,
    y: d.py,
    dx: 0,
    dy: 0,
    active: false,
  }));

  const levers = level.levers.map((l) => ({
    id: l.id,
    x: l.x,
    y: l.y,
    c: l.c,
    active: false,
    cooldown: 0,
  }));

  const plates = level.plates.map((p) => ({
    id: p.id,
    x: p.x,
    y: p.y,
    c: p.c,
    active: false,
  }));

  const diamonds = level.diamonds.map((d) => ({
    id: d.id,
    x: d.x,
    y: d.y,
    t: d.t,
    collected: false,
  }));

  const movables = level.movables.map((m) => ({
    id: m.id,
    k: m.k,
    x: m.x,
    y: m.y,
    vx: 0,
    vy: 0,
    size: m.k === "ball" ? BALL_SIZE : BOX_SIZE,
    onGround: false,
    rot: 0,
  }));

  const makePlayer = (role) => {
    const sp = level.spawn[role];
    return {
      role,
      x: sp[0],
      y: sp[1],
      vx: 0,
      vy: 0,
      w: PLAYER_W,
      h: PLAYER_H,
      dir: 1,
      onGround: false,
      coyote: 0,
      jumpBuf: 0,
      atGate: false,
      dead: false,
      deathReason: null,
      anim: 0,
      blinkTimer: 2.0 + Math.random() * 2.5,
      blinking: false,
    };
  };

  return {
    level,
    w: level.w || 32,
    h: level.h || 32,
    blocks,
    slopes,
    fluids: level.fluids,
    hangs: level.hangs || [],
    gates: level.gates,
    doors,
    levers,
    plates,
    diamonds,
    movables,
    players: {
      fire: makePlayer("fire"),
      water: makePlayer("water"),
    },
    elapsedMs: 0,
    fireCount: 0,
    waterCount: 0,
    totalFireDiamonds: diamonds.filter((d) => d.t === "fire").length,
    totalWaterDiamonds: diamonds.filter((d) => d.t === "water").length,
  };
}

function aabbOverlap(ax, ay, aw, ah, bx, by, bw, bh) {
  return (
    Math.abs(ax - bx) < (aw + bw) * 0.5 &&
    Math.abs(ay - by) < (ah + bh) * 0.5
  );
}

/**
 * Returns the ramp surface Y at world X if within the floor slope's horizontal span,
 * otherwise null.
 */
function slopeSurfaceY(sl, px) {
  if (!sl.isFloorRamp) return null;
  if (px < sl.rampL[0] - 0.02 || px > sl.rampR[0] + 0.02) return null;
  const t = Math.max(0, Math.min(1, (px - sl.rampL[0]) / (sl.rampR[0] - sl.rampL[0])));
  return sl.rampL[1] + (sl.rampR[1] - sl.rampL[1]) * t;
}

function gatherSolids(world) {
  const solids = [];
  for (const b of world.blocks) solids.push(b);
  for (const d of world.doors) solids.push(d);
  return solids;
}

export function isColorActive(world, color) {
  for (const l of world.levers) {
    if (l.c === color && l.active) return true;
  }
  for (const p of world.plates) {
    if (p.c === color && p.active) return true;
  }
  return false;
}

export function stepDoors(world, dt) {
  for (const d of world.doors) {
    d.active = isColorActive(world, d.c);
    const tx = d.active ? d.ax : d.px;
    const ty = d.active ? d.ay : d.py;
    const oldX = d.x;
    const oldY = d.y;
    const dx = tx - d.x;
    const dy = ty - d.y;
    const dist = Math.hypot(dx, dy);
    const maxStep = DOOR_SPEED * dt;
    if (dist <= maxStep) {
      d.x = tx;
      d.y = ty;
    } else if (dist > 0.0001) {
      d.x += (dx / dist) * maxStep;
      d.y += (dy / dist) * maxStep;
    }
    d.dx = d.x - oldX;
    d.dy = d.y - oldY;
  }
}

function moveAndCollideBody(body, w, h, world, dt, solids, allowStepUp = true) {
  // Carry rider with moving door underneath
  if (body.ridingDoor) {
    body.x += body.ridingDoor.dx;
    body.y += body.ridingDoor.dy;
    body.ridingDoor = null;
  }

  // Horizontal move (resolve only genuine side collisions, never ceiling/floor overlaps)
  const prevX = body.x;
  body.x += body.vx * dt;
  for (const s of solids) {
    if (!aabbOverlap(body.x, body.y, w, h, s.x, s.y, s.w, s.h)) continue;
    const overlapX = (w + s.w) * 0.5 - Math.abs(body.x - s.x);
    const overlapY = (h + s.h) * 0.5 - Math.abs(body.y - s.y);
    // If body was already horizontally inside this block (ceiling/floor), let vertical pass handle it
    const wasInsideX = Math.abs(prevX - s.x) < (w + s.w) * 0.5 - 0.08;
    if (wasInsideX && overlapY < overlapX) {
      continue;
    }
    // Allow tiny step-up onto door edges
    if (allowStepUp && body.onGround && overlapY < 0.28 && body.y < s.y) {
      body.y -= overlapY;
      continue;
    }
    if (body.x < s.x) body.x -= overlapX;
    else body.x += overlapX;
    body.vx = 0;
  }

  // World horizontal clamp
  body.x = Math.max(w * 0.5, Math.min(world.w - w * 0.5, body.x));

  // Vertical move
  body.y += body.vy * dt;
  body.onGround = false;

  for (const s of solids) {
    if (!aabbOverlap(body.x, body.y, w, h, s.x, s.y, s.w, s.h)) continue;
    const overlapY = (h + s.h) * 0.5 - Math.abs(body.y - s.y);
    if (body.y < s.y) {
      body.y -= overlapY;
      if (body.vy >= 0) {
        body.vy = 0;
        body.onGround = true;
        if ("dx" in s) body.ridingDoor = s;
      }
    } else {
      body.y += overlapY;
      if (body.vy < 0) body.vy = 0;
    }
  }

  // Floor slope ramps (smooth climbing and descending!)
  const footXLeft = body.x - w * 0.25;
  const footXRight = body.x + w * 0.25;
  const bottom = body.y + h * 0.5;
  for (const sl of world.slopes) {
    if (!sl.isFloorRamp) continue;
    if (body.x + w * 0.45 < sl.minX || body.x - w * 0.45 > sl.maxX) continue;
    if (bottom < sl.minY - 0.1 || body.y - h * 0.5 > sl.maxY + 0.1) continue;

    // Sample the highest walkable surface under the body's foot span
    let surfY = null;
    for (const sx of [footXLeft, body.x, footXRight]) {
      const sy = slopeSurfaceY(sl, sx);
      if (sy !== null && (surfY === null || sy < surfY)) surfY = sy;
    }
    if (surfY !== null && bottom >= surfY - 0.05 && bottom <= surfY + 0.65 && body.vy >= -0.5) {
      body.y = surfY - h * 0.5;
      body.vy = 0;
      body.onGround = true;
    }
  }

  // World bounds safety
  if (body.y > world.h + 2) {
    body.y = world.h - 2;
    body.vy = 0;
  }
}

export function stepLocalPlayer(world, role, input, dt, events) {
  const p = world.players[role];
  if (p.dead) return;

  // Update blink & run animation
  p.blinkTimer -= dt;
  if (p.blinkTimer <= 0) {
    if (p.blinking) {
      p.blinking = false;
      p.blinkTimer = 2.4 + Math.random() * 2.8;
    } else {
      p.blinking = true;
      p.blinkTimer = 0.13;
    }
  }

  // Horizontal velocity
  const targetDir = (input.right ? 1 : 0) - (input.left ? 1 : 0);
  if (targetDir !== 0) {
    p.dir = targetDir;
    p.vx += (targetDir * MOVE_SPEED - p.vx) * Math.min(1, dt * 18);
    p.anim += dt * 11;
  } else {
    p.vx *= Math.pow(0.0005, dt);
    if (Math.abs(p.vx) < 0.05) p.vx = 0;
  }

  // Coyote time + jump buffering
  if (p.onGround) p.coyote = COYOTE_TIME;
  else p.coyote = Math.max(0, p.coyote - dt);

  if (input.jumpPressed) p.jumpBuf = JUMP_BUFFER;
  else p.jumpBuf = Math.max(0, p.jumpBuf - dt);

  if (p.jumpBuf > 0 && p.coyote > 0) {
    p.vy = -JUMP_SPEED;
    p.onGround = false;
    p.coyote = 0;
    p.jumpBuf = 0;
    p.ridingDoor = null;
    events.onJump?.(p);
  }

  p.vy = Math.min(MAX_FALL, p.vy + GRAVITY * dt);

  const solids = gatherSolids(world);
  // Treat movables as pushable solid blocks for the local player
  for (const m of world.movables) {
    const overlapY = Math.abs(p.y - m.y) < (p.h + m.size) * 0.45;
    if (overlapY && Math.abs(p.x - m.x) < (p.w + m.size) * 0.55 && targetDir !== 0) {
      const pushingRight = targetDir > 0 && m.x > p.x;
      const pushingLeft = targetDir < 0 && m.x < p.x;
      if (pushingRight || pushingLeft) {
        m.vx = targetDir * (m.k === "ball" ? 4.4 : 2.9);
      }
    }
    solids.push({ x: m.x, y: m.y, w: m.size, h: m.size });
  }

  moveAndCollideBody(p, p.w, p.h, world, dt, solids, true);

  // Lever interaction (walk through lever center to toggle with cooldown)
  for (const l of world.levers) {
    if (l.cooldown > 0) {
      l.cooldown -= dt;
      continue;
    }
    if (aabbOverlap(p.x, p.y, p.w, p.h, l.x, l.y, 0.85, 0.9)) {
      if (Math.abs(p.vx) > 1.2) {
        l.active = !l.active;
        l.cooldown = 0.65;
        events.onLever?.(l.id, l.active);
      }
    }
  }

  // Collect matching diamonds
  for (const d of world.diamonds) {
    if (d.collected || d.t !== role) continue;
    if (Math.hypot(p.x - d.x, p.y - d.y) < 0.78) {
      d.collected = true;
      if (d.t === "fire") world.fireCount++;
      else world.waterCount++;
      events.onDiamond?.(d);
    }
  }

  // Fluid hazard check (forgiving hitbox inset so edges feel fair)
  for (const f of world.fluids) {
    if (aabbOverlap(p.x, p.y + 0.14, p.w * 0.72, p.h * 0.72, f.x, f.y + 0.12, 0.88, 0.62)) {
      const lethal =
        f.t === "acid" ||
        (role === "fire" && f.t === "water") ||
        (role === "water" && f.t === "fire");
      if (lethal) {
        p.dead = true;
        p.deathReason = f.t;
        events.onDeath?.(p, f.t);
        return;
      }
    }
  }

  // Exit gate check
  const g = world.gates[role];
  p.atGate = Math.hypot(p.x - g[0], p.y - g[1]) < 0.95;
}

export function stepMovables(world, dt) {
  const solids = gatherSolids(world);
  for (const m of world.movables) {
    m.vy = Math.min(MAX_FALL, m.vy + GRAVITY * dt);
    const prevX = m.x;
    moveAndCollideBody(m, m.size, m.size, world, dt, solids, false);
    if (m.k === "ball") {
      m.rot += (m.x - prevX) / (m.size * 0.5);
      m.vx *= Math.pow(0.18, dt);
    } else {
      m.vx *= Math.pow(0.0001, dt);
    }
    if (Math.abs(m.vx) < 0.03) m.vx = 0;
  }
}

export function stepPlates(world, events) {
  const players = [world.players.fire, world.players.water];
  for (const pl of world.plates) {
    let pressed = false;
    for (const p of players) {
      if (!p.dead && aabbOverlap(p.x, p.y + p.h * 0.25, p.w, p.h * 0.55, pl.x, pl.y, 1.85, 0.65)) {
        pressed = true;
        break;
      }
    }
    if (!pressed) {
      for (const m of world.movables) {
        if (aabbOverlap(m.x, m.y, m.size, m.size, pl.x, pl.y, 1.85, 0.72)) {
          pressed = true;
          break;
        }
      }
    }
    if (pressed !== pl.active) {
      pl.active = pressed;
      events.onPlate?.(pl.id, pressed);
    }
  }
}
