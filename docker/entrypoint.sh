#!/bin/sh
# Bring the database up to date, then start the app.
# Set SKIP_MIGRATIONS=1 if you run migrations as a separate step (e.g. several app copies).
set -e
if [ "${SKIP_MIGRATIONS:-0}" != "1" ]; then
  java $JAVA_OPTS -jar emogram.jar migrate
fi
exec java $JAVA_OPTS -jar emogram.jar
