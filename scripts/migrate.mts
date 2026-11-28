/**
 * Applies any database migrations that haven't run yet. Safe to run on every start.
 * The Docker image runs this before the app starts (see docker/entrypoint.sh).
 *
 *   DATABASE_URL=... node scripts/migrate.mjs     (bundled form, in the image)
 */
import { config } from "dotenv";
import { drizzle } from "drizzle-orm/postgres-js";
import { migrate } from "drizzle-orm/postgres-js/migrator";
import postgres from "postgres";

config({ path: ".env.local", quiet: true });

const url = process.env.DATABASE_URL;
if (!url) {
  console.error("DATABASE_URL is not set.");
  process.exit(1);
}
const client = postgres(url, { max: 1, onnotice: () => {} });
try {
  await migrate(drizzle(client), { migrationsFolder: process.env.MIGRATIONS_DIR ?? "drizzle" });
  console.log("Database is up to date.");
} catch (e) {
  console.error("Migration failed:", e instanceof Error ? e.message : e);
  process.exitCode = 1;
} finally {
  await client.end();
}
