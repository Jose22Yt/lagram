import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  createWorld,
  stepDoors,
  stepMovables,
  stepLocalPlayer,
  stepPlates,
} from '../client/src/physics.js';

const levels = JSON.parse(
  readFileSync(new URL('../client/data/levels.json', import.meta.url)),
);
const dt = 1 / 60;
for (const role of ['fire', 'water']) {
  for (const level of levels) {
    const w = createWorld(level),
      p = w.players[role];
    for (let i = 0; i < 120; i++) {
      stepDoors(w, dt, role);
      stepMovables(w, dt);
      stepLocalPlayer(w, role, {}, dt, {});
      stepPlates(w, {}, role);
    }
    assert.ok(
      !p.dead && p.onGround && Math.abs(p.x - level.spawn[role][0]) < 1,
      'Spawn ' + role + ' level ' + level.n,
    );
    const [gx, gy] = w.gates[role];
    Object.assign(p, {
      x: gx,
      y: gy,
      vx: 0,
      vy: 0,
      onGround: false,
      ridingDoor: null,
    });
    for (let i = 0; i < 60; i++) stepLocalPlayer(w, role, {}, dt, {});
    assert.ok(
      p.atGate && p.onGround && !p.dead,
      'Gate ' + role + ' level ' + level.n,
    );
    for (const h of w.hangs) {
      const top = h.y - h.h / 2;
      Object.assign(p, {
        x: h.x,
        y: top - p.h / 2,
        vx: 0,
        vy: 0,
        onGround: false,
        ridingDoor: null,
      });
      for (let i = 0; i < 30; i++) stepLocalPlayer(w, role, {}, dt, {});
      assert.ok(
        !p.dead && p.onGround && Math.abs(p.y + p.h / 2 - top) < 1e-5,
        'Support ' + level.n + ' at ' + h.x + ',' + top,
      );
    }
  }

  // Play from spawn using only left/right and a held or tapped jump.
  for (const n of [2, 16]) {
    const w = createWorld(levels[n - 1]),
      p = w.players[role];
    function go(target, hold = 0) {
      for (let i = 0; i < 250; i++) {
        const diff =
          n === 16 && hold === 45 && i < 12 ? 0 : target - p.x - p.vx * 0.09;
        stepDoors(w, dt, role);
        stepMovables(w, dt);
        stepLocalPlayer(
          w,
          role,
          {
            right: diff > 0.06,
            left: diff < -0.06,
            jumpHeld: i < hold,
            jumpPressed: hold > 0 && i === 0,
          },
          dt,
          {},
        );
        stepPlates(w, {}, role);
        assert.ok(!p.dead, role + ' died at ' + p.x);
        if (
          i > 5 &&
          Math.abs(target - p.x) < 0.19 &&
          p.onGround &&
          Math.abs(p.vx) < 1.3
        )
          return;
      }
      assert.fail(
        role +
          ' stuck in ' +
          n +
          ' aiming for ' +
          target +
          ' at ' +
          p.x +
          ',' +
          p.y +
          ' vx ' +
          p.vx +
          ' grounded ' +
          p.onGround,
      );
    }
    if (n === 2) {
      go(role === 'water' ? 3.4 : 15.4);
      go(role === 'water' ? 9 : 22, 45);
      go(26.5);
      go(30, 45);
      go(23, 45);
      go(1.6);
      for (const x of [5, 9, 15, 21, 25, 27.5, 30, 26, 23, 19, 10]) go(x, 45);
    } else {
      go(4.3);
      for (const x of [5.6, 8, 12, 16, 20, 24, 28, 30]) go(x, 7);
      go(28, 45);
      for (const x of [24, 20, 16, 12, 8, 4, 8, 12, 16, 20, 24, 28]) go(x, 7);
    }
    go(w.gates[role][0]);
    assert.ok(p.atGate, role + ' missed exit on ' + n);
  }
}
console.log(
  'Both roles passed spawn, exits, suspended supports and routes 2 and 16.',
);

// Both players share the same world. One holds the purple plate until
// the other reaches the upper switch, then both head for their exits.
{
  const w = createWorld(levels[0]);
  function go(r, x, hold = 0, wait = 0, delay = 0) {
    let p = w.players[r];
    for (let i = 0; i < 300; i++) {
      stepDoors(w, dt);
      stepMovables(w, dt);
      for (let q of ['fire', 'water']) {
        let d = q === r && i >= delay ? x - p.x - p.vx * 0.09 : 0;
        stepLocalPlayer(
          w,
          q,
          {
            right: d > 0.06,
            left: d < -0.06,
            jumpHeld: q === r && i < hold,
            jumpPressed: q === r && hold > 0 && !i,
          },
          dt,
          {},
        );
      }
      stepPlates(w, {});
      if (
        p.dead ||
        (i > 5 + wait &&
          Math.abs(x - p.x) < 0.19 &&
          p.onGround &&
          Math.abs(p.vx) < 1.3)
      )
        break;
    }
    assert.ok(!p.dead && Math.abs(p.x - x) < 0.2, r + ' missed ' + x);
  }
  for (let r of ['fire', 'water']) {
    go(r, 12.8);
    go(r, 18.5, 15);
    go(r, 19.8);
    go(r, 25, 15);
    go(r, 26.4);
    go(r, 30, 18);
    go(r, 24, 25);
    go(r, 22.6);
    go(r, 16, 28);
    go(r, 3.6);
    go(r, 2, 25, 0, 1);
    go(r, 7, 30);
    go(r, 9);
  }
  for (let r of ['fire', 'water']) {
    go(r, 28.5);
    go(r, 30, 35, 0, 10);
    go(r, 25, 30, 0, 12);
  }
  for (let r of ['fire', 'water']) {
    go(r, 16);
    go(r, 7);
    go(r, 5, 20);
    go(r, 9, 35);
    go(r, 16);
    go(r, w.gates[r][0]);
  }

  assert.ok(w.players.fire.atGate && w.players.water.atGate);
  console.log('Level 1 cooperative route passed.');
}

// Per action: direction, maximum ticks, held jump ticks, run end, run start.
// Finish jumps on landing. Delay one player on shared mechanisms in 41 and 44.
const recordings = JSON.parse(
  readFileSync(new URL('./route_inputs.json', import.meta.url)),
);
for (const [n, inputs] of Object.entries(recordings)) {
  const w = createWorld(levels[n - 1]),
    rs = ['fire', 'water'],
    plans = rs.map((r) => inputs[r]),
    ticks = [0, 0];
  for (let i = 0; i < 9000; i++) {
    stepDoors(w, 1 / 60);
    stepMovables(w, 1 / 60);
    for (let k = 0; k < 2; k++) {
      let r = rs[k],
        p = w.players[r],
        a = plans[k][0] || [0, 1, 0, 0, 0],
        [sign, dur, hold, run, delay] = a,
        t = ticks[k]++,
        d = t >= delay && t < run ? sign : 0;
      stepLocalPlayer(
        w,
        r,
        {
          left: d < 0,
          right: d > 0,
          jumpPressed: t === 0 && hold > 0,
          jumpHeld: t < hold,
        },
        1 / 60,
        {},
      );
      assert.ok(!p.dead, r + ' died on level ' + n + ' at tick ' + i);
      if (t + 1 === dur || (hold && t > 3 && p.onGround)) {
        plans[k].shift();
        ticks[k] = 0;
      }
    }
    stepPlates(w, {});
    if (!plans.some((x) => x.length)) break;
  }

  for (const role of rs)
    assert.ok(w.players[role].atGate, role + ' missed exit ' + n);
  console.log('Cooperative route passed:', n);
}
