import "server-only";
import { eq } from "drizzle-orm";
import { redirect } from "next/navigation";
import { cache } from "react";
import { db, schema } from "@/db";
import { readSession } from "./session";

export type CurrentUser = {
  id: string;
  username: string;
  displayName: string;
  role: "researcher" | "interviewee";
  mustChangePassword: boolean;
};

/** The signed-in user, or null. Read once per request. */
export const getCurrentUser = cache(async (): Promise<CurrentUser | null> => {
  const session = await readSession();
  if (!session) return null;
  const [u] = await db.select().from(schema.users).where(eq(schema.users.id, session.userId)).limit(1);
  if (!u) return null;
  return { id: u.id, username: u.username, displayName: u.displayName, role: u.role, mustChangePassword: u.mustChangePassword };
});

/**
 * Use at the top of every page and action that needs a signed-in user. Sends people to
 * sign in, to change a temporary password, or home if they have the wrong role.
 */
export async function requireUser(role?: CurrentUser["role"], { allowTemporaryPassword = false } = {}) {
  const user = await getCurrentUser();
  if (!user) redirect("/sign-in");
  if (user.mustChangePassword && !allowTemporaryPassword) redirect("/account/password");
  if (role && user.role !== role) redirect("/");
  return user;
}

export const homeFor = (user: CurrentUser) => (user.role === "researcher" ? "/r" : "/g");
