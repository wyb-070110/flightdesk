-- FlightDesk 云端数据库（D1）
CREATE TABLE IF NOT EXISTS flights (
  id          TEXT PRIMARY KEY,      -- 航班号-日期-出发机场
  flight_no   TEXT NOT NULL,
  date        TEXT NOT NULL,         -- 出发当地日期 YYYY-MM-DD
  dep         TEXT,
  data        TEXT NOT NULL,         -- Flight JSON（与 Mac 版 Codable 一致）
  track       TEXT NOT NULL DEFAULT '[]',
  added_at    TEXT NOT NULL,
  last_polled INTEGER NOT NULL DEFAULT 0,
  last_error  TEXT
);
CREATE INDEX IF NOT EXISTS flights_no_date ON flights (flight_no, date);

CREATE TABLE IF NOT EXISTS mail_pending (id TEXT PRIMARY KEY, data TEXT NOT NULL, created_at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS mail_seen    (id TEXT PRIMARY KEY, at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS weather_cache (key TEXT PRIMARY KEY, data TEXT NOT NULL, at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL);
