"use server";

import { eq } from "drizzle-orm";
import { redirect } from "next/navigation";
import { db, schema } from "@/db";
import { getCurrentUser, homeFor, requireUser } from "@/lib/auth/dal";
import { MIN_PASSWORD_LENGTH, hashPassword, normaliseUsername, verifyPassword } from "@/lib/auth/password";
import { endAllSessions, endSession, startSession } from "@/lib/auth/session";
import { getProjectByInvite, joinProject } from "@/lib/data";

export type FormState = { error?: string; values?: Record<string, string> } | undefined;

const str = (fd: FormData, k: string) => String(fd.get(k) ?? "");
const WRONG = "That username and password don't match. Check them and try again.";

async function checkCredentials(fd: FormData) {
  const username = normaliseUsername(str(fd, "username"));
  if (!username) return null;
  const [u] = await db.select().from(schema.users).where(eq(schema.users.username, username)).limit(1);
  if (!u || !(await verifyPassword(u.passwordHash, str(fd, "password")))) return null;
  return u;
}

function checkNewPassword(password: string, confirm: string) {
  if (password.length < MIN_PASSWORD_LENGTH) return `Choose a password of at least ${MIN_PASSWORD_LENGTH} characters.`;
  if (password !== confirm) return "The two passwords don't match.";
  return null;
}

export async function signIn(_: FormState, fd: FormData): Promise<FormState> {
  const u = await checkCredentials(fd);
  if (!u) return { error: WRONG, values: { username: str(fd, "username") } };
  await startSession(u.id);
  redirect(u.mustChangePassword ? "/account/password" : homeFor(u));
}

export async function signOut() {
  await endSession();
  redirect("/sign-in");
}

export async function changePassword(_: FormState, fd: FormData): Promise<FormState> {
  const user = await requireUser(undefined, { allowTemporaryPassword: true });
  const [row] = await db.select().from(schema.users).where(eq(schema.users.id, user.id)).limit(1);
  if (!(await verifyPassword(row.passwordHash, str(fd, "current")))) return { error: "Your current password isn't right." };
  const problem = checkNewPassword(str(fd, "password"), str(fd, "confirm"));
  if (problem) return { error: problem };
  if (str(fd, "password") === str(fd, "current")) return { error: "Choose a password that's different from your current one." };
  await db
    .update(schema.users)
    .set({ passwordHash: await hashPassword(str(fd, "password")), mustChangePassword: false })
    .where(eq(schema.users.id, user.id));
  await endAllSessions(user.id);
  await startSession(user.id);
  redirect(homeFor(user));
}

async function inviteOrError(token: string) {
  const invite = await getProjectByInvite(token);
  return invite;
}

const CONSENT_MISSING = "Please tick the box to confirm you agree before joining.";

/** New Interviewee: create an account from the invite link and join the Project. */
export async function joinWithNewAccount(token: string, _: FormState, fd: FormData): Promise<FormState> {
  const values = { displayName: str(fd, "displayName"), username: str(fd, "username") };
  const invite = await inviteOrError(token);
  if (!invite) return { error: "This invite link no longer works. Ask your Researcher for a new one.", values };
  if (fd.get("consent") !== "on") return { error: CONSENT_MISSING, values };
  const displayName = values.displayName.trim();
  if (!displayName || displayName.length > 80) return { error: "Enter your name (up to 80 characters).", values };
  const username = normaliseUsername(values.username);
  if (!username) return { error: "Usernames are 3 to 32 characters: letters, numbers, dots, dashes or underscores.", values };
  const problem = checkNewPassword(str(fd, "password"), str(fd, "confirm"));
  if (problem) return { error: problem, values };

  const inserted = await db
    .insert(schema.users)
    .values({ username, displayName, passwordHash: await hashPassword(str(fd, "password")), role: "interviewee" })
    .onConflictDoNothing()
    .returning({ id: schema.users.id });
  if (!inserted.length) return { error: `The username "${username}" is taken. Try another, or sign in below if it's yours.`, values };

  await joinProject(invite.project.id, inserted[0].id);
  await startSession(inserted[0].id);
  redirect(`/g/${invite.project.id}`);
}

/** Existing Interviewee who isn't signed in: sign in and join. */
export async function joinWithExistingAccount(token: string, _: FormState, fd: FormData): Promise<FormState> {
  const values = { username: str(fd, "username") };
  const invite = await inviteOrError(token);
  if (!invite) return { error: "This invite link no longer works. Ask your Researcher for a new one.", values };
  if (fd.get("consent") !== "on") return { error: CONSENT_MISSING, values };
  const u = await checkCredentials(fd);
  if (!u) return { error: WRONG, values };
  if (u.role !== "interviewee") return { error: "Researcher accounts can't join a Project as an Interviewee.", values };
  await joinProject(invite.project.id, u.id);
  await startSession(u.id);
  redirect(u.mustChangePassword ? "/account/password" : `/g/${invite.project.id}`);
}

/** Already signed in as an Interviewee: just consent and join. */
export async function joinSignedIn(token: string, _: FormState, fd: FormData): Promise<FormState> {
  const user = await getCurrentUser();
  if (!user || user.role !== "interviewee") return { error: "Sign in as an Interviewee to join." };
  const invite = await inviteOrError(token);
  if (!invite) return { error: "This invite link no longer works. Ask your Researcher for a new one." };
  if (fd.get("consent") !== "on") return { error: CONSENT_MISSING };
  await joinProject(invite.project.id, user.id);
  redirect(`/g/${invite.project.id}`);
}
