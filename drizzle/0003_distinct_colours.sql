-- Colours were handed out by counting people, so after someone left, the next to join could
-- get a colour already in use. In Projects where two people share a colour, give everyone a
-- fresh one in the order they joined.
UPDATE "participants" AS pa
SET "color_index" = renumbered.idx
FROM (
  SELECT "id", (row_number() OVER (PARTITION BY "project_id" ORDER BY "joined_at", "id") - 1) % 10 AS idx
  FROM "participants"
  WHERE "project_id" IN (
    SELECT "project_id" FROM "participants" GROUP BY "project_id"
    HAVING count(*) > count(DISTINCT "color_index")
  )
) AS renumbered
WHERE pa."id" = renumbered."id";
