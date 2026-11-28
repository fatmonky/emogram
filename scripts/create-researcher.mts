/**
 * Creates a Researcher account with a temporary password, which they must change when they
 * first sign in. Researchers can't sign up through the app; Interviewees join by invite link.
 *
 *   npm run researcher:create -- <username> "<Display name>"
 */
import { config } from "dotenv";
import { hash } from "@node-rs/argon2";
import { randomInt } from "node:crypto";
import { drizzle } from "drizzle-orm/postgres-js";
import postgres from "postgres";
import { users } from "../src/db/schema";

config({ path: ".env.local" });

const [rawUsername, displayName] = process.argv.slice(2).filter((a) => a !== "--");
const username = rawUsername?.trim().toLowerCase();
if (!username || !/^[a-z0-9._-]{3,32}$/.test(username) || !displayName?.trim()) {
  console.error('Usage: npm run researcher:create -- <username> "<Display name>"');
  console.error("Usernames are 3–32 lower-case letters, digits, dots, dashes or underscores.");
  process.exit(1);
}

const words = ["amber", "brook", "cedar", "delta", "ember", "fable", "grove", "harbor", "meadow", "pebble", "river", "willow"];
const temp = `${words[randomInt(words.length)]}-${words[randomInt(words.length)]}-${words[randomInt(words.length)]}-${randomInt(10, 100)}`;

const client = postgres(process.env.DATABASE_URL!);
try {
  await drizzle(client).insert(users).values({
    username,
    displayName: displayName.trim(),
    passwordHash: await hash(temp),
    role: "researcher",
    mustChangePassword: true,
  });
  console.log(`Created Researcher "${username}". Temporary password: ${temp}`);
  console.log("They'll be asked to choose a new password when they first sign in.");
} catch (e) {
  const msg = e instanceof Error ? e.message : String(e);
  console.error(msg.includes("unique") ? `The username "${username}" is already taken.` : msg);
  process.exitCode = 1;
} finally {
  await client.end();
}
