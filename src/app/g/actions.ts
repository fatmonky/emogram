"use server";

import { and, eq } from "drizzle-orm";
import { redirect } from "next/navigation";
import { db, schema } from "@/db";
import { requireUser } from "@/lib/auth/dal";
import { getMyGram } from "@/lib/data";

const { grams, participants } = schema;
const mine = (projectId: string, userId: string) => and(eq(grams.projectId, projectId), eq(grams.userId, userId));

/** "I'm done": the Researcher can now see this Gram. */
export async function markDone(projectId: string) {
  const user = await requireUser("interviewee");
  await getMyGram(projectId, user.id);
  await db.update(grams).set({ status: "done", doneAt: new Date() }).where(mine(projectId, user.id));
}

/** Reopen to edit. The Researcher can't see the Gram again until it's done. */
export async function reopen(projectId: string) {
  const user = await requireUser("interviewee");
  await getMyGram(projectId, user.id);
  await db.update(grams).set({ status: "draft", doneAt: null }).where(mine(projectId, user.id));
}

export async function markWalkthroughSeen(projectId: string) {
  const user = await requireUser("interviewee");
  await db
    .update(participants)
    .set({ walkthroughSeenAt: new Date() })
    .where(and(eq(participants.projectId, projectId), eq(participants.userId, user.id)));
}

/** Deletes the Interviewee's Gram and takes them out of the Project. */
export async function leaveProject(projectId: string) {
  const user = await requireUser("interviewee");
  await getMyGram(projectId, user.id);
  await db.transaction(async (tx) => {
    await tx.delete(grams).where(mine(projectId, user.id));
    await tx.delete(participants).where(and(eq(participants.projectId, projectId), eq(participants.userId, user.id)));
  });
  redirect("/g?left=1");
}
