/** Resets the test database and creates a Researcher with a temporary password. */
import { config } from "dotenv";
import { hash } from "@node-rs/argon2";
import { sql } from "drizzle-orm";
import { drizzle } from "drizzle-orm/postgres-js";
import { migrate } from "drizzle-orm/postgres-js/migrator";
import postgres from "postgres";
import { users } from "../src/db/schema";
import { E2E_RESEARCHER } from "./fixtures";

export default async function globalSetup() {
  config({ path: ".env.local" });
  const url = process.env.TEST_DATABASE_URL;
  if (!url) throw new Error("TEST_DATABASE_URL is not set");
  const client = postgres(url, { onnotice: () => {} });
  const db = drizzle(client);
  await migrate(db, { migrationsFolder: "drizzle" });
  await db.execute(sql`truncate users, sessions, projects, participants, grams cascade`);
  await db.insert(users).values({
    username: E2E_RESEARCHER.username,
    displayName: E2E_RESEARCHER.name,
    passwordHash: await hash(E2E_RESEARCHER.temporary),
    role: "researcher",
    mustChangePassword: true,
  });
  await client.end();
}
