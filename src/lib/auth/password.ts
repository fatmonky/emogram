import "server-only";
import { hash, verify } from "@node-rs/argon2";
import { randomInt } from "node:crypto";

export const MIN_PASSWORD_LENGTH = 10;

export function hashPassword(password: string) {
  return hash(password);
}

export async function verifyPassword(passwordHash: string, password: string) {
  try {
    return await verify(passwordHash, password);
  } catch {
    return false;
  }
}

const WORDS = [
  "amber", "brook", "cedar", "delta", "ember", "fable", "grove", "harbor", "island", "jasper",
  "kettle", "lantern", "meadow", "nectar", "orchid", "pebble", "quartz", "river", "saffron", "timber",
  "umber", "violet", "willow", "yarrow", "zephyr", "basil", "cobalt", "drift", "falcon", "garnet",
];

/** A readable temporary password, e.g. "meadow-cobalt-river-42". The person must change it on next sign-in. */
export function temporaryPassword() {
  const pick = () => WORDS[randomInt(WORDS.length)];
  return `${pick()}-${pick()}-${pick()}-${randomInt(10, 100)}`;
}

/** Lower-case letters, digits, dots, dashes and underscores; 3 to 32 characters. */
export function normaliseUsername(raw: string): string | null {
  const u = raw.trim().toLowerCase();
  return /^[a-z0-9._-]{3,32}$/.test(u) ? u : null;
}
