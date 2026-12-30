import { mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { DatabaseSync } from "node:sqlite";

const __dirname = dirname(fileURLToPath(import.meta.url));
const DEFAULT_DB_PATH = join(__dirname, "..", "data", "progress.db");

export class ProgressStore {
  constructor(dbPath = process.env.FW_DB_PATH || DEFAULT_DB_PATH) {
    mkdirSync(dirname(dbPath), { recursive: true });
    this.db = new DatabaseSync(dbPath);
    this.db.exec(`
      PRAGMA journal_mode = WAL;
      CREATE TABLE IF NOT EXISTS pairs (
        pair_id TEXT PRIMARY KEY,
        unlocked_level INTEGER NOT NULL DEFAULT 1,
        last_level INTEGER NOT NULL DEFAULT 1,
        roles_json TEXT NOT NULL DEFAULT '{}',
        updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS level_records (
        pair_id TEXT NOT NULL,
        level_num INTEGER NOT NULL,
        completed INTEGER NOT NULL DEFAULT 0,
        best_time_ms INTEGER,
        best_fire_diamonds INTEGER NOT NULL DEFAULT 0,
        best_water_diamonds INTEGER NOT NULL DEFAULT 0,
        completions INTEGER NOT NULL DEFAULT 0,
        updated_at INTEGER NOT NULL,
        PRIMARY KEY (pair_id, level_num)
      );
    `);

    const pairColumns = this.db.prepare("PRAGMA table_info(pairs)").all();
    if (!pairColumns.some((col) => col.name === "last_level")) {
      this.db.exec("ALTER TABLE pairs ADD COLUMN last_level INTEGER NOT NULL DEFAULT 1");
    }

    this._getPair = this.db.prepare(
      "SELECT pair_id, unlocked_level, last_level, roles_json, updated_at FROM pairs WHERE pair_id = ?"
    );
    this._upsertPair = this.db.prepare(`
      INSERT INTO pairs (pair_id, unlocked_level, last_level, roles_json, updated_at)
      VALUES (?, ?, ?, ?, ?)
      ON CONFLICT(pair_id) DO UPDATE SET
        unlocked_level = excluded.unlocked_level,
        last_level = excluded.last_level,
        roles_json = excluded.roles_json,
        updated_at = excluded.updated_at
    `);
    this._getRecords = this.db.prepare(
      "SELECT level_num, completed, best_time_ms, best_fire_diamonds, best_water_diamonds, completions FROM level_records WHERE pair_id = ? ORDER BY level_num ASC"
    );
    this._getRecord = this.db.prepare(
      "SELECT level_num, completed, best_time_ms, best_fire_diamonds, best_water_diamonds, completions FROM level_records WHERE pair_id = ? AND level_num = ?"
    );
    this._upsertRecord = this.db.prepare(`
      INSERT INTO level_records (pair_id, level_num, completed, best_time_ms, best_fire_diamonds, best_water_diamonds, completions, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT(pair_id, level_num) DO UPDATE SET
        completed = MAX(level_records.completed, excluded.completed),
        best_time_ms = CASE
          WHEN level_records.best_time_ms IS NULL THEN excluded.best_time_ms
          WHEN excluded.best_time_ms IS NULL THEN level_records.best_time_ms
          ELSE MIN(level_records.best_time_ms, excluded.best_time_ms)
        END,
        best_fire_diamonds = MAX(level_records.best_fire_diamonds, excluded.best_fire_diamonds),
        best_water_diamonds = MAX(level_records.best_water_diamonds, excluded.best_water_diamonds),
        completions = level_records.completions + 1,
        updated_at = excluded.updated_at
    `);
  }

  getOrCreatePair(pairId, userA, userB) {
    let row = this._getPair.get(pairId);
    if (!row) {
      const a = String(Math.min(Number(userA), Number(userB)));
      const b = String(Math.max(Number(userA), Number(userB)));
      const roles = { [a]: "fire", [b]: "water" };
      const now = Date.now();
      this._upsertPair.run(pairId, 1, 1, JSON.stringify(roles), now);
      row = {
        pair_id: pairId,
        unlocked_level: 1,
        last_level: 1,
        roles_json: JSON.stringify(roles),
        updated_at: now,
      };
    }
    return this._format(row);
  }

  getProgress(pairId) {
    const row = this._getPair.get(pairId);
    if (!row) return null;
    return this._format(row);
  }

  saveRoles(pairId, roles) {
    const row = this._getPair.get(pairId);
    const unlocked = row ? row.unlocked_level : 1;
    const lastLevel = row ? row.last_level || 1 : 1;
    this._upsertPair.run(pairId, unlocked, lastLevel, JSON.stringify(roles), Date.now());
  }

  saveLastLevel(pairId, levelNum) {
    const row = this._getPair.get(pairId);
    const unlocked = row ? row.unlocked_level : 1;
    const rolesJson = row ? row.roles_json : "{}";
    const safeLevel = Math.max(1, Math.floor(Number(levelNum) || 1));
    this._upsertPair.run(pairId, unlocked, safeLevel, rolesJson, Date.now());
  }

  recordCompletion(pairId, levelNum, maxLevels, timeMs, fireDiamonds, waterDiamonds) {
    const now = Date.now();
    const row = this._getPair.get(pairId);
    const rolesJson = row ? row.roles_json : "{}";
    const curUnlocked = row ? row.unlocked_level : 1;
    const nextLevel = Math.min(maxLevels, levelNum + 1);
    const nextUnlocked = Math.min(maxLevels, Math.max(curUnlocked, nextLevel));

    const safeTime = Number.isFinite(timeMs) && timeMs > 0 ? Math.round(timeMs) : null;
    this._upsertRecord.run(
      pairId,
      levelNum,
      1,
      safeTime,
      Math.max(0, Math.round(fireDiamonds || 0)),
      Math.max(0, Math.round(waterDiamonds || 0)),
      1,
      now
    );
    this._upsertPair.run(pairId, nextUnlocked, nextLevel, rolesJson, now);
    return this.getProgress(pairId);
  }

  _format(row) {
    let roles = {};
    try {
      roles = JSON.parse(row.roles_json || "{}");
    } catch {
      roles = {};
    }
    const recs = this._getRecords.all(row.pair_id);
    const levels = {};
    let completedCount = 0;
    for (const r of recs) {
      const completed = Boolean(r.completed);
      if (completed) completedCount++;
      levels[String(r.level_num)] = {
        completed,
        bestTimeMs: r.best_time_ms,
        bestFireDiamonds: r.best_fire_diamonds,
        bestWaterDiamonds: r.best_water_diamonds,
        completions: r.completions,
      };
    }
    return {
      pairId: row.pair_id,
      unlockedLevel: row.unlocked_level,
      lastLevel: row.last_level || 1,
      completedCount,
      totalLevels: 50,
      roles,
      levels,
      updatedAt: row.updated_at,
    };
  }

  close() {
    this.db.close();
  }
}
