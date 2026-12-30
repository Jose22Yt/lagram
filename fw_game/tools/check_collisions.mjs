import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createWorld, stepDoors, stepLocalPlayer, MOVE_SPEED, MAX_FALL } from '../client/src/physics.js';

const [level] = JSON.parse(readFileSync(new URL('../client/data/levels.json', import.meta.url)));
const dt = 1 / 60;
function near(actual, expected) {
  assert.ok(Math.abs(actual - expected) < 1e-7, `expected ${expected}, got ${actual}`);
}

for (const role of ['fire', 'water']) {
  // Level 1: hold right on the lowered purple lift, then ride it back up.
  const world = createWorld(level);
  const lift = world.doors.find(d => d.c === 'purple');
  const plate = world.plates.find(s => s.c === lift.c);
  plate.active = true;
  lift.y = lift.ay;
  const p = world.players[role];
  Object.assign(p, { x: lift.x, y: lift.y - (lift.h + p.h) / 2, onGround: true });
  for (let tick = 0; tick < 240; tick++) {
    if (tick === 120) plate.active = false;
    stepDoors(world, dt);
    stepLocalPlayer(world, role, { right: true }, dt, {});
    near(p.y, lift.y - (lift.h + p.h) / 2);
    assert.equal(p.ridingDoor, lift);
    if (tick >= 9) near(p.x, 31 - p.w / 2);
  }

  // Walk up the two-tile ramp on the way back to the left wall in level 1.
  const ramp = createWorld(level);
  const walker = ramp.players[role];
  Object.assign(walker, { x: 16, y: 25.47, onGround: true });
  for (let tick = 0; tick < 300; tick++) {
    const y = walker.y;
    stepLocalPlayer(ramp, role, { left: true }, dt, {});
    assert.ok(Math.abs(walker.y - y) < 0.25);
  }
  near(walker.x, 1 + walker.w / 2);
  near(walker.y, 24 - walker.h / 2);

  // Slide down either tiled wall at terminal speed, jump against it, then leave.
  for (const sign of [-1, 1]) {
    const blocks = [[16, 20.5, 32, 1, 0]];
    for (let y = 0; y < 20; y++) blocks.push([16 + sign * 15.5, y + 0.5, 1, 1, 0]);
    const room = createWorld({ ...level, blocks, slopes: [], doors: [], movables: [], fluids: [] });
    const player = room.players[role];
    const limit = 16 + sign * (15 - player.w / 2);
    Object.assign(player, { x: limit - sign * 0.05, y: 5, vx: sign * MOVE_SPEED, vy: MAX_FALL });
    for (let tick = 0; tick < 150; tick++) {
      const y = player.y;
      stepLocalPlayer(room, role, { left: sign < 0, right: sign > 0, jumpPressed: tick === 70 }, dt, {});
      near(player.x, limit);
      assert.ok(Math.abs(player.y - y) <= MAX_FALL * dt + 1e-7);
      if (tick === 85) assert.ok(player.y < 18);
    }
    near(player.y, 20 - player.h / 2);
    stepLocalPlayer(room, role, { left: sign > 0, right: sign < 0 }, dt, {});
    assert.ok(sign * (player.x - limit) < 0);
  }
}
console.log('Wall, jump and purple lift checks passed for both players.');
