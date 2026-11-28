import "server-only";
import { createHash, randomBytes } from "node:crypto";
import { eq } from "drizzle-orm";
import { cookies } from "next/headers";
import { db, schema } from "@/db";

const COOKIE = "emogram_session";
const DAY = 24 * 60 * 60 * 1000;
const LIFETIME = 30 * DAY;

const hashToken = (token: string) => createHash("sha256").update(token).digest("hex");

/** Starts a session and sets the cookie. Call from a Server Action or Route Handler. */
export async function startSession(userId: string) {
  const token = randomBytes(32).toString("base64url");
  const expiresAt = new Date(Date.now() + LIFETIME);
  await db.insert(schema.sessions).values({ id: hashToken(token), userId, expiresAt });
  (await cookies()).set(COOKIE, token, {
    httpOnly: true,
    sameSite: "lax",
    // Secure (HTTPS-only) in production. COOKIE_SECURE=false allows a production build over
    // plain http, e.g. the Docker image on a laptop.
    secure: process.env.COOKIE_SECURE ? process.env.COOKIE_SECURE !== "false" : process.env.NODE_ENV === "production",
    path: "/",
    expires: expiresAt,
  });
}

/** The signed-in user's id, or null. Extends the session when it's past half its life. */
export async function readSession(): Promise<{ userId: string } | null> {
  const token = (await cookies()).get(COOKIE)?.value;
  if (!token) return null;
  const id = hashToken(token);
  const [row] = await db.select().from(schema.sessions).where(eq(schema.sessions.id, id)).limit(1);
  if (!row) return null;
  if (row.expiresAt.getTime() < Date.now()) {
    await db.delete(schema.sessions).where(eq(schema.sessions.id, id));
    return null;
  }
  if (row.expiresAt.getTime() - Date.now() < LIFETIME / 2) {
    await db.update(schema.sessions).set({ expiresAt: new Date(Date.now() + LIFETIME) }).where(eq(schema.sessions.id, id));
  }
  return { userId: row.userId };
}

export async function endSession() {
  const jar = await cookies();
  const token = jar.get(COOKIE)?.value;
  if (token) await db.delete(schema.sessions).where(eq(schema.sessions.id, hashToken(token)));
  jar.delete(COOKIE);
}

/** Signs a user out everywhere, e.g. after a Researcher resets their password. */
export async function endAllSessions(userId: string) {
  await db.delete(schema.sessions).where(eq(schema.sessions.userId, userId));
}
