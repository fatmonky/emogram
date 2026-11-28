#!/bin/sh
# Bring the database up to date, then start the app.
# Set SKIP_MIGRATIONS=1 if you run migrations as a separate step (e.g. several app copies).
set -e
if [ "${SKIP_MIGRATIONS:-0}" != "1" ]; then
  node scripts/migrate.mjs
fi
exec node server.js
