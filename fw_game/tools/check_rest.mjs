// Compare sleeping bodies with an always-awake simulation, including network corrections.
import assert from "node:assert/strict";
import {readFileSync} from "node:fs";
import {createWorld, stepDoors, stepMovables} from "../client/src/physics.js";

const levels = JSON.parse(readFileSync(new URL("../client/data/levels.json", import.meta.url)));
let resting = 0;
for (const level of levels) {
  const reference = createWorld(level);
  const actual = createWorld(level);
  for (let i = 0; i < 540; i++) {
    for (const w of [reference, actual]) {
      if (i % 120 === 90) for (const p of w.plates) p.active = !p.active;
      if (i === 185) for (const m of w.movables) m.vx = 3;
      if (i === 335) for (const m of w.movables) m.y -= .6;
      if (w === reference) for (const m of w.movables) m.restX = NaN;
      stepDoors(w, 1/60);
      stepMovables(w, 1/60);
    }
    actual.movables.forEach((m, k) => {
      const ref = reference.movables[k];
      if (m.restX === m.x) resting++;
      for (const key of ["x", "y", "vx", "vy", "rot", "onGround"]) {
        assert.equal(m[key], ref[key], `level ${level.n} tick ${i} object ${k} ${key}`);
      }
    });
  }
}
assert.ok(resting > 0);
console.log("Resting-body parity passed across", levels.length, "levels");
