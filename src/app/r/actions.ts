"use server";

import { randomBytes } from "node:crypto";
import { and, eq, sql } from "drizzle-orm";
import { revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { db, schema } from "@/db";
import { requireUser } from "@/lib/auth/dal";
import { hashPassword, temporaryPassword } from "@/lib/auth/password";
import { endAllSessions } from "@/lib/auth/session";
import { getOwnedProject } from "@/lib/data";
import { DEFAULT_STICKY_COLOR, isStickyColor } from "@/lib/gram/stickyColors";

export type ProjectFormState = { error?: string; saved?: boolean } | undefined;
export type ResetState = { error?: string; temporary?: string } | undefined;

const newInviteToken = () => randomBytes(18).toString("base64url");

function readProjectFields(fd: FormData) {
  const name = String(fd.get("name") ?? "").trim();
  const primer = String(fd.get("primer") ?? "").trim();
  if (!name || name.length > 120) return { error: "Give the Project a name (up to 120 characters)." };
  if (!primer || primer.length > 1200) return { error: "Write a Primer (up to 1,200 characters)." };
  return { name, primer };
}

export async function createProject(_: ProjectFormState, fd: FormData): Promise<ProjectFormState> {
  const user = await requireUser("researcher");
  const fields = readProjectFields(fd);
  if ("error" in fields) return { error: fields.error };
  if (fd.get("consent") !== "on") return { error: "Tick the box to confirm consent before creating the Project." };
  const [p] = await db
    .insert(schema.projects)
    .values({ ...fields, researcherId: user.id, inviteToken: newInviteToken(), consentConfirmedAt: new Date() })
    .returning({ id: schema.projects.id });
  redirect(`/r/p/${p.id}`);
}

export async function updateProject(projectId: string, _: ProjectFormState, fd: FormData): Promise<ProjectFormState> {
  const user = await requireUser("researcher");
  await getOwnedProject(projectId, user.id);
  const fields = readProjectFields(fd);
  if ("error" in fields) return { error: fields.error };
  await db.update(schema.projects).set(fields).where(eq(schema.projects.id, projectId));
  revalidatePath(`/r/p/${projectId}`);
  return { saved: true };
}

/** Replaces the invite link; the old one stops working. */
export async function replaceInviteLink(projectId: string) {
  const user = await requireUser("researcher");
  await getOwnedProject(projectId, user.id);
  await db.update(schema.projects).set({ inviteToken: newInviteToken() }).where(eq(schema.projects.id, projectId));
  revalidatePath(`/r/p/${projectId}`);
}

async function requireParticipant(projectId: string, userId: string) {
  const user = await requireUser("researcher");
  await getOwnedProject(projectId, user.id);
  const [row] = await db
    .select({ id: schema.participants.id })
    .from(schema.participants)
    .where(and(eq(schema.participants.projectId, projectId), eq(schema.participants.userId, userId)))
    .limit(1);
  return row ?? null;
}

/** Gives an Interviewee in this Project a temporary password, shown once to the Researcher. */
export async function resetPassword(projectId: string, userId: string): Promise<ResetState> {
  if (!(await requireParticipant(projectId, userId))) return { error: "That person isn't in this Project." };
  const temporary = temporaryPassword();
  await db
    .update(schema.users)
    .set({ passwordHash: await hashPassword(temporary), mustChangePassword: true })
    .where(eq(schema.users.id, userId));
  await endAllSessions(userId);
  return { temporary };
}

/** Deletes an Interviewee's Gram and removes them from the Project. Exports already made aren't affected. */
export async function deleteParticipantGram(projectId: string, userId: string) {
  if (!(await requireParticipant(projectId, userId))) return;
  await db.transaction(async (tx) => {
    await tx.delete(schema.grams).where(and(eq(schema.grams.projectId, projectId), eq(schema.grams.userId, userId)));
    await tx
      .delete(schema.participants)
      .where(and(eq(schema.participants.projectId, projectId), eq(schema.participants.userId, userId)));
  });
  revalidatePath(`/r/p/${projectId}`);
}

/**
 * Colours one Sticky on a Gram, as the Researcher reads it. Yellow clears the colour.
 * Only the colour map changes; the Interviewee's Stickies are never written here.
 */
export async function setStickyColor(projectId: string, gramId: string, stickyId: string, color: string) {
  const user = await requireUser("researcher");
  await getOwnedProject(projectId, user.id);
  if (!isStickyColor(color) || !/^[\w-]{1,40}$/.test(stickyId) || !/^[0-9a-f-]{36}$/i.test(gramId)) {
    return { error: "That colour can't be used." };
  }
  const where = and(eq(schema.grams.id, gramId), eq(schema.grams.projectId, projectId), eq(schema.grams.status, "done"));
  const [row] = await db
    .update(schema.grams)
    .set({
      stickyColors:
        color === DEFAULT_STICKY_COLOR
          ? sql`${schema.grams.stickyColors} - ${stickyId}::text`
          : sql`${schema.grams.stickyColors} || jsonb_build_object(${stickyId}::text, ${color}::text)`,
    })
    .where(where)
    .returning({ id: schema.grams.id });
  if (!row) return { error: "That Gram isn't available. It may have been reopened by its Interviewee." };
  revalidatePath(`/r/p/${projectId}/gram/${gramId}`);
  revalidatePath(`/r/p/${projectId}/overlay`);
  return { ok: true as const };
}
