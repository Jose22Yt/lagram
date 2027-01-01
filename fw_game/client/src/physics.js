/**
 * Deterministic fixed-timestep 2D platformer physics for Fire & Water.
 * Coordinates are in level grid units: X in [0..32] right, Y in [0..32] down.
 *
 * - Full Triangle-vs-AABB SAT collision for ALL slopes (floor ramps, ceilings, overhangs, vertical backs)
 * - Smooth walkable ramp snapping when approaching floor ramps from above
 * - Automatic sub-stepping to prevent tunneling through thin floors or moving doors
 * - Local/remote split plate authority to eliminate multiplayer plate bouncing
 */

export const GRAVITY = 28.0;
export const MAX_FALL = 16.5;
export const MOVE_SPEED = 6.6;
export const JUMP_SPEED = 15.9;
export const PLAYER_W = 0.72;
export const PLAYER_H = 0.98;
export const BOX_SIZE = 0.94;
export const BALL_SIZE = 0.92;
export const COYOTE_TIME = 0.11;
export const JUMP_BUFFER = 0.12;
export const DOOR_SPEED = 3.2;

const MAX_SUBSTEP_DIST = 0.24;
const EPS = 1e-5;

function buildSlopeMeta(s) {
  const verts = s.pts.map(([dx, dy]) => [s.x + dx, s.y + dy]);
  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  let cx = 0, cy = 0;
  for (const [vx, vy] of verts) {
    if (vx < minX) minX = vx;
    if (vy < minY) minY = vy;
    if (vx > maxX) maxX = vx;
    if (vy > maxY) maxY = vy;
    cx += vx;
    cy += vy;
  }
  cx /= verts.length;
  cy /= verts.length;

  // Precompute outward unit edge normals for fast zero-allocation SAT
  const axes = [];
  for (let i = 0; i < verts.length; i++) {
    const a = verts[i];
    const b = verts[(i + 1) % verts.length];
    const ex = b[0] - a[0];
    const ey = b[1] - a[1];
    const len = Math.hypot(ex, ey);
    if (len < EPS) continue;
    let nx = -ey / len;
    let ny = ex / len;
    // Ensure normal points outward (away from triangle centroid)
    const mx = (a[0] + b[0]) * 0.5;
    const my = (a[1] + b[1]) * 0.5;
    if (nx * (mx - cx) + ny * (my - cy) < 0) {
      nx = -nx;
      ny = -ny;
    }
    axes.push([nx, ny]);
  }

  // Detect upward-facing walkable hypotenuse (floor ramp)
  let isFloorRamp = false;
  let rampL = null;
  let rampR = null;
  const minXs = verts.filter((v) => Math.abs(v[0] - minX) < 0.05);
  const maxXs = verts.filter((v) => Math.abs(v[0] - maxX) < 0.05);
  if (minXs.length >= 1 && maxXs.length >= 1) {
    const topL = minXs.reduce((a, b) => (a[1] < b[1] ? a : b));
    const topR = maxXs.reduce((a, b) => (a[1] < b[1] ? a : b));
    const midY = (topL[1] + topR[1]) * 0.5;
    if (midY <= cy + 0.05 && Math.abs(topL[1] - topR[1]) > 0.2) {
      isFloorRamp = true;
      rampL = topL;
      rampR = topR;
    }
  }

  return {
    x: s.x,
    y: s.y,
    w: s.w,
    h: s.h,
    rz: s.rz,
    verts,
    axes,
    minX,
    minY,
    maxX,
    maxY,
    isFloorRamp,
    rampL,
    rampR,
  };
}

export function createWorld(level) {
  // The low ceiling clips the first two jumps. Give both lanes a dry landing.
  if (level.n === 1) {
    const landing = f => f.y === 31.5 && (f.x === 16.5 || f.x === 23.5);
    level = {
      ...level,
      blocks: level.blocks.concat(level.fluids.filter(landing).map(f => [f.x, f.y, 1, 1, 0])),
      fluids: level.fluids.filter(f => !landing(f)),
    };
  }
  // Leave takeoff room above the suspended staircase. Keep unrelated
  // slopes and the outer ceiling intact, including the topmost row.
  if (level.n === 16) {
    level = {
      ...level,
      slopes: level.slopes.filter(s => !level.hangs.some(h =>
        Math.abs(h.x - s.x) < 1 && s.y === h.y - 2)),
      blocks: level.blocks.filter(([x,y]) => y < 1 || !level.hangs.some(h =>
        Math.abs(h.x - x) < 1 && y < h.y && y >= h.y - 5)),
    };
  }
  const blocks = level.blocks.map(([x, y, w, h, variant]) => ({ x, y, w, h, variant }));
  const slopes = level.slopes.map(buildSlopeMeta);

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
    plateGate: d.w < d.h && level.plates.some(pl => pl.c === d.c),
    active: false,
  }));

  const levers = level.levers.map((l) => ({
    id: l.id,
    x: l.x,
    y: l.y,
    c: l.c,
    active: false,
    cooldown: 0,
    touched: { fire: false, water: false },
  }));

  const plates = level.plates.map((p) => ({
    id: p.id,
    x: p.x,
    y: p.y,
    c: p.c,
    active: false,
    localActive: false,
    remoteActive: false,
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

  // Collision order stays constant. Live references track doors and pushed objects.
  for (const m of movables) m.w = m.h = m.size;
  // The lower lane between stacked pools must clear the player's head.
  const ledges = (level.hangs || []).map(({x,y}) => ({x, y:y-.32, w:2, h:.36}));
  const pools = level.fluids.map(({x,y,t}) => ({x, y:y-.15, w:1, h:.7, t}));
  const terrainSolids = blocks.concat(ledges, pools, doors);
  const playerSolids = terrainSolids.concat(movables);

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
    terrainSolids,
    playerSolids,
    slopes,
    fluids: level.fluids,
    hangs: ledges,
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
  const span = sl.rampR[0] - sl.rampL[0];
  if (Math.abs(span) < EPS) return null;
  const t = Math.max(0, Math.min(1, (px - sl.rampL[0]) / span));
  return sl.rampL[1] + (sl.rampR[1] - sl.rampL[1]) * t;
}

/**
 * Exact 2D SAT between axis-aligned box (cx, cy, hw, hh) and triangle sl.
 * Returns { nx, ny, depth } pointing from triangle -> box (direction to push box out), or null.
 */
function satBoxVsTriangle(cx, cy, hw, hh, sl) {
  // Fast bbox reject
  if (cx + hw <= sl.minX || cx - hw >= sl.maxX || cy + hh <= sl.minY || cy - hh >= sl.maxY) {
    return null;
  }

  let minOverlap = Infinity;
  let bestNx = 0;
  let bestNy = 0;

  // Test box X axis (1, 0)
  {
    const overlap = Math.min(cx + hw, sl.maxX) - Math.max(cx - hw, sl.minX);
    if (overlap <= 0) return null;
    if (overlap < minOverlap) {
      minOverlap = overlap;
      bestNx = cx < (sl.minX + sl.maxX) * 0.5 ? -1 : 1;
      bestNy = 0;
    }
  }
  // Test box Y axis (0, 1)
  {
    const overlap = Math.min(cy + hh, sl.maxY) - Math.max(cy - hh, sl.minY);
    if (overlap <= 0) return null;
    if (overlap < minOverlap) {
      minOverlap = overlap;
      bestNx = 0;
      bestNy = cy < (sl.minY + sl.maxY) * 0.5 ? -1 : 1;
    }
  }

  // Test triangle edge normals
  const verts = sl.verts;
  const axes = sl.axes;
  for (let i = 0; i < axes.length; i++) {
    const nx = axes[i][0];
    const ny = axes[i][1];

    // Project box onto axis
    const cProj = cx * nx + cy * ny;
    const rProj = hw * Math.abs(nx) + hh * Math.abs(ny);
    const bMin = cProj - rProj;
    const bMax = cProj + rProj;

    // Project triangle onto axis
    let tMin = Infinity;
    let tMax = -Infinity;
    for (let j = 0; j < verts.length; j++) {
      const p = verts[j][0] * nx + verts[j][1] * ny;
      if (p < tMin) tMin = p;
      if (p > tMax) tMax = p;
    }

    const overlap = Math.min(bMax, tMax) - Math.max(bMin, tMin);
    if (overlap <= 0) return null;
    if (overlap < minOverlap) {
      minOverlap = overlap;
      const tMid = (tMin + tMax) * 0.5;
      if (cProj < tMid) {
        bestNx = -nx;
        bestNy = -ny;
      } else {
        bestNx = nx;
        bestNy = ny;
      }
    }
  }

  return { nx: bestNx, ny: bestNy, depth: minOverlap };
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

// Move a contacted body along the face that actually reached it. Resolving
// a vertical lift as horizontal overlap would eject the player sideways.
function liftContact(d, b, dx, dy, solids, slopes, commit) {
  const sx = (b.w + d.w) / 2, sy = (b.h + d.h) / 2;
  const x = b.x - d.x, y = b.y - d.y;
  let tx = b.x, ty = b.y;
  if (b.onGround && Math.abs(y + sy) < EPS && Math.abs(x) < sx - EPS) {
    tx += dx;
    ty += dy;
  } else if (Math.abs(x - dx) < sx - EPS && Math.abs(y - dy) < sy - EPS) {
    if (Math.abs(y) >= sy - EPS) ty = d.y + dy + Math.sign(y) * sy;
    else if (Math.abs(x) >= sx - EPS) tx = d.x + dx + Math.sign(x) * sx;
    else return true;
  } else return true;
  for (const s of solids) {
    if (s === d || s === b) continue;
    if (aabbOverlap(tx, ty, b.w-2*EPS, b.h-2*EPS, s.x,s.y,s.w,s.h)) {
      // Let a horizontal belt slide out from under a rider at a wall.
      if (ty === b.y && y <= -sy + EPS) return true;
      return false;
    }
  }
  for (const sl of slopes) {
    if (satBoxVsTriangle(tx,ty,b.w/2-EPS,b.h/2-EPS,sl)) return false;
  }
  if (commit) { b.x = tx; b.y = ty; }
  return true;
}

export function stepDoors(world, dt, role = null) {
  for (const d of world.doors) {
    d.active = isColorActive(world, d.c);
    if (d.plateGate) {
      // Leave enough time to walk through a gate after stepping off its plate.
      d.grace = d.active ? 1.55 : Math.max(0, (d.grace || 0) - dt);
      d.active = d.grace > 0;
    }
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
    if (!d.dx && !d.dy) continue;
    d.x = oldX;
    d.y = oldY;
    // Check the whole move before carrying anybody into a ceiling or wall.
    for (let pass = 0; pass < 2; pass++) {
      const canMove = b => b.dead || liftContact(d,b,d.dx,d.dy,world.playerSolids,world.slopes,pass === 1);
      if ((!role || role === "fire") && !canMove(world.players.fire) ||
          (!role || role === "water") && !canMove(world.players.water) ||
          !world.movables.every(canMove)) {
        d.dx = d.dy = 0;
        break;
      }
    }
    d.x += d.dx;
    d.y += d.dy;
  }
}

// A seam in a tiled wall is not a step. Check headroom before raising the body.
function canStepOnto(x, w, h, step, solids) {
  const y = step.y - (step.h + h) * 0.5;
  for (const s of solids) {
    if (s !== step && aabbOverlap(x, y, w - 2 * EPS, h - 2 * EPS, s.x, s.y, s.w, s.h)) return false;
  }
  return true;
}

function moveAndCollideSubstep(body, w, h, world, dt, solids, allowStepUp) {
  const hw = w * 0.5;
  const hh = h * 0.5;
  const prevX = body.x;
  const prevY = body.y;
  const prevBottom = prevY + hh;

  // 1. Horizontal move against blocks/doors/movables
  body.x += body.vx * dt;
  for (let i = 0; i < solids.length; i++) {
    const s = solids[i];
    if (!aabbOverlap(body.x, body.y, w - 2 * EPS, h, s.x, s.y, s.w, s.h)) continue;
    const overlapY = (h + s.h) * 0.5 - Math.abs(body.y - s.y);
    // Skip only if body was strictly above or below this block before horizontal move
    if (Math.abs(prevY - s.y) >= (h + s.h) * 0.5 - 0.025) {
      continue;
    }
    // Allow small step-up onto door edges / floor seams when walking on ground
    if (allowStepUp && body.onGround && overlapY < 0.24 && body.y < s.y &&
        canStepOnto(body.x, w, h, s, solids)) {
      body.y -= overlapY;
      continue;
    }
    if (body.x < s.x) body.x = s.x - (w + s.w) * 0.5;
    else body.x = s.x + (w + s.w) * 0.5;
    body.vx = 0;
  }

  // World horizontal clamp
  body.x = Math.max(hw, Math.min(world.w - hw, body.x));

  // 2. Vertical move against blocks/doors/movables
  body.y += body.vy * dt;
  let grounded = false;

  for (let i = 0; i < solids.length; i++) {
    const s = solids[i];
    // A flush wall contact can round a few ulps inside a tile. Resolving it
    // vertically would eject the body through successive rows of wall.
    if (Math.abs(body.x - s.x) >= (w + s.w) * 0.5 - EPS) continue;
    const overlapY = (h + s.h) * 0.5 - Math.abs(body.y - s.y);
    if (overlapY <= 0) continue;
    if (body.y < s.y) {
      body.y -= overlapY;
      if (body.vy >= 0) {
        body.vy = 0;
        grounded = true;
        if ("dx" in s) body.ridingDoor = s;
      }
    } else {
      body.y += overlapY;
      if (body.vy < 0) body.vy = 0;
    }
  }

  // 3. Smooth upward walkable ramp snap for floor ramps (only when approaching from above)
  const footXLeft = body.x - w * 0.5;
  const footXRight = body.x + w * 0.5;
  const bottom = body.y + hh;
  let snappedSlopes;

  for (let i = 0; i < world.slopes.length; i++) {
    const sl = world.slopes[i];
    if (!sl.isFloorRamp) continue;
    if (body.x + hw < sl.minX || body.x - hw > sl.maxX) continue;
    if (bottom < sl.minY - 0.15 || body.y - hh > sl.maxY + 0.15) continue;

    let surfY = null;
    for (const sx of [footXLeft, body.x, footXRight]) {
      const sy = slopeSurfaceY(sl, sx);
      if (sy !== null && (surfY === null || sy < surfY)) surfY = sy;
    }
    if (
      surfY !== null &&
      prevBottom <= surfY + 0.34 &&
      bottom >= surfY - 0.04 &&
      bottom <= surfY + 0.52 &&
      body.vy >= -0.35
    ) {
      body.y = surfY - hh;
      body.vy = 0;
      grounded = true;
      (snappedSlopes ??= []).push(sl);
    }
  }

  let correctedBySlope = false;
  // 4. Full SAT solid collision against ALL slopes (ceilings, overhangs, undersides, vertical backs)
  for (let i = 0; i < world.slopes.length; i++) {
    const sl = world.slopes[i];
    if (snappedSlopes?.includes(sl)) continue;
    const hit = satBoxVsTriangle(body.x, body.y, hw, hh, sl);
    if (!hit) continue;

    correctedBySlope = true;
    body.x += hit.nx * hit.depth;
    body.y += hit.ny * hit.depth;

    if (hit.ny < -0.5) {
      if (body.vy > 0) body.vy = 0;
      grounded = true;
    } else if (hit.ny > 0.5) {
      if (body.vy < 0) body.vy = 0;
    }
    if (Math.abs(hit.nx) > 0.5) {
      if ((hit.nx > 0 && body.vx < 0) || (hit.nx < 0 && body.vx > 0)) {
        body.vx = 0;
      }
    }
  }

  // Re-clamp horizontal bounds after SAT resolution
  body.x = Math.max(hw, Math.min(world.w - hw, body.x));

  // World vertical safety clamp
  if (body.y < hh) {
    body.y = hh;
    if (body.vy < 0) body.vy = 0;
  } else if (body.y > world.h - hh) {
    body.y = world.h - hh;
    if (body.vy > 0) body.vy = 0;
    grounded = true;
  }

  // A slope correction may point into the adjacent wall. Reject that
  // displacement before the next tick can resolve it on the opposite face.
  if (correctedBySlope) {
    for (const s of solids) {
      if (aabbOverlap(body.x,body.y,w-2*EPS,h-2*EPS,s.x,s.y,s.w,s.h) &&
          !aabbOverlap(prevX,prevY,w-2*EPS,h-2*EPS,s.x,s.y,s.w,s.h)) {
        body.x = prevX;
        body.y = prevY;
        body.vx = 0;
        return;
      }
    }
  }
  body.onGround = grounded;
}

function moveAndCollideBody(body, w, h, world, dt, solids, allowStepUp = true) {
  body.ridingDoor = null;
  const moveDist = Math.max(Math.abs(body.vx * dt), Math.abs(body.vy * dt));
  const steps = moveDist > MAX_SUBSTEP_DIST ? Math.min(4, Math.ceil(moveDist / MAX_SUBSTEP_DIST)) : 1;
  const subDt = dt / steps;
  for (let s = 0; s < steps; s++) {
    moveAndCollideSubstep(body, w, h, world, subDt, solids, allowStepUp);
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

  // A tap clears a two-tile step. Hold for the four-tile suspended stairs.
  if (!input.jumpHeld && p.vy < -11.8) p.vy = -11.8;
  p.vy = Math.min(MAX_FALL, p.vy + GRAVITY * dt);

  const solids = world.playerSolids;
  // Treat movables as pushable solid blocks for the local player
  for (const m of world.movables) {
    const overlapY = Math.abs(p.y - m.y) < (p.h + m.size) * 0.45;
    if (overlapY && Math.abs(p.x - m.x) < (p.w + m.size) * 0.55 && targetDir !== 0) {
      const pushingRight = targetDir > 0 && m.x > p.x;
      const pushingLeft = targetDir < 0 && m.x < p.x;
      if (pushingRight || pushingLeft) {
        events.onPush?.(m.id);
        m.vx = targetDir * (m.k === "ball" ? 4.4 : 2.9);
      }
    }
  }

  moveAndCollideBody(p, p.w, p.h, world, dt, solids, true);

  // One toggle per crossing, even if a player reverses inside the switch.
  for (const l of world.levers) {
    l.cooldown = Math.max(0, l.cooldown - dt);
    if (!aabbOverlap(p.x, p.y, p.w, p.h, l.x, l.y, 0.85, 0.9)) {
      l.touched[role] = false;
    } else if (!l.touched[role] && Math.abs(p.vx) > 1.2) {
      l.touched[role] = true;
      if (l.cooldown === 0) {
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
    if (Math.abs(p.x - f.x) < .5 + p.w * .32 &&
        p.y + p.h / 2 >= f.y - .5 - EPS && p.y < f.y) {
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
  const solids = world.terrainSolids;
  if (!world.movables.length) return;
  const shifting = world.doors.some(d => d.dx || d.dy);
  for (const m of world.movables) {
    // Only terrain and doors support these bodies. Network corrections, a push,
    // or a moving lift invalidate the previous resting contact immediately.
    if (!shifting && m.onGround && m.vx === 0 && m.vy === 0 &&
        m.restX === m.x && m.restY === m.y) continue;
    const atRest = !shifting && m.vx === 0 && m.vy === 0;
    const prevY = m.y;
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
    m.restX = atRest && m.x === prevX && m.y === prevY ? m.x : NaN;
    m.restY = m.y;
  }
}

/**
 * Local-authoritative pressure plate evaluation:
 * Each client only detects its own player (+ movables) and combines with remoteActive,
 * preventing 60 Hz overwrite bouncing between interpolated partner positions.
 */
export function stepPlates(world, events, myRole = null) {
  if (!world.plates.length) return;
  const localPlayers = myRole
    ? [world.players[myRole]]
    : [world.players.fire, world.players.water];

  for (const pl of world.plates) {
    let localPressed = false;
    for (const p of localPlayers) {
      if (p && !p.dead && aabbOverlap(p.x, p.y + p.h * 0.25, p.w, p.h * 0.55, pl.x, pl.y, 1.85, 0.65)) {
        localPressed = true;
        break;
      }
    }
    if (!localPressed) {
      for (const m of world.movables) {
        if (aabbOverlap(m.x, m.y, m.size, m.size, pl.x, pl.y, 1.85, 0.72)) {
          localPressed = true;
          break;
        }
      }
    }

    const prevLocal = Boolean(pl.localActive);
    pl.localActive = localPressed;
    const combined = Boolean(pl.localActive || pl.remoteActive);

    if (localPressed !== prevLocal) {
      pl.active = combined;
      events.onPlate?.(pl.id, localPressed);
    } else {
      pl.active = combined;
    }
  }
}
