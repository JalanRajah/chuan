-- Run in Perfetto's SQL query tab on a single-process Chuan measurement.
-- Group each directed route separately, with one tap per selection. During a warm
-- route do not use HOME, reload or in-page links. The result is a pre-draw proxy.
WITH
  selections AS (
    SELECT id, ts, SUBSTR(name, LENGTH('Chuan.select.') + 1) AS route,
      LEAD(ts) OVER (ORDER BY ts, id) AS next_ts
    FROM slice WHERE name GLOB 'Chuan.select.*'
  ),
  samples AS (
    SELECT s.id, s.ts, s.route,
      CASE
        WHEN COUNT(CASE WHEN m.name = 'Chuan.reuseError' THEN 1 END) > 0 THEN 'error'
        WHEN COUNT(CASE WHEN m.name = 'Chuan.reuseLoading' THEN 1 END) > 0 THEN 'loading'
        WHEN COUNT(CASE WHEN m.name = 'Chuan.reuseReady' THEN 1 END) > 0 THEN 'warm'
        ELSE 'cold_or_rebuild'
      END AS kind,
      COUNT(CASE WHEN m.name = 'Chuan.create' THEN 1 END) AS created,
      COUNT(CASE WHEN m.name IN ('Chuan.destroy', 'Chuan.rendererGone') THEN 1 END) AS destroyed,
      COUNT(CASE WHEN m.name IN ('Chuan.loadUrl', 'Chuan.reload') THEN 1 END) AS requested,
      (MIN(CASE WHEN m.name = 'Chuan.visualPreDraw' THEN m.ts END) - s.ts) / 1e6 AS ms
    FROM selections s LEFT JOIN slice m
      ON m.ts >= s.ts AND (s.next_ts IS NULL OR m.ts < s.next_ts) AND m.name GLOB 'Chuan.*'
    GROUP BY s.id, s.ts, s.route
  ),
  ranked AS (
    SELECT *, ROW_NUMBER() OVER (PARTITION BY route, kind ORDER BY ms IS NULL, ms) AS pos,
      COUNT(ms) OVER (PARTITION BY route, kind) AS valid
    FROM samples
  )
SELECT route, kind, COUNT(*) AS selections, COUNT(ms) AS observed, COUNT(*) - COUNT(ms) AS unobserved,
  SUM(created) AS creations, SUM(destroyed) AS destructions, SUM(requested) AS requests,
  ROUND(MAX(CASE WHEN pos = (valid * 50 + 99) / 100 THEN ms END), 2) AS predraw_p50_ms,
  ROUND(MAX(CASE WHEN pos = (valid * 95 + 99) / 100 THEN ms END), 2) AS predraw_p95_ms
FROM ranked
GROUP BY route, kind
ORDER BY route, kind;
