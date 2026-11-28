import "server-only";
import { and, asc, desc, eq } from "drizzle-orm";
import { notFound } from "next/navigation";
import { z } from "zod";
import { db, schema } from "@/db";

const { users, projects, participants, grams } = schema;

const isUuid = (id: string) => z.uuid().safeParse(id).success;

// ---------- Researcher ----------

export async function listProjects(researcherId: string) {
  return db.select().from(projects).where(eq(projects.researcherId, researcherId)).orderBy(desc(projects.createdAt));
}

/** The Project, if it belongs to this Researcher; otherwise a 404. */
export async function getOwnedProject(projectId: string, researcherId: string) {
  if (!isUuid(projectId)) notFound();
  const [p] = await db
    .select()
    .from(projects)
    .where(and(eq(projects.id, projectId), eq(projects.researcherId, researcherId)))
    .limit(1);
  if (!p) notFound();
  return p;
}

/** Everyone who joined, with their Gram's status but not its content. */
export async function listParticipants(projectId: string) {
  return db
    .select({
      participantId: participants.id,
      userId: users.id,
      username: users.username,
      displayName: users.displayName,
      colorIndex: participants.colorIndex,
      joinedAt: participants.joinedAt,
      gramId: grams.id,
      status: grams.status,
      stickyCount: grams.stickies,
      updatedAt: grams.updatedAt,
      doneAt: grams.doneAt,
    })
    .from(participants)
    .innerJoin(users, eq(users.id, participants.userId))
    .leftJoin(grams, and(eq(grams.projectId, participants.projectId), eq(grams.userId, participants.userId)))
    .where(eq(participants.projectId, projectId))
    .orderBy(asc(participants.joinedAt))
    .then((rows) => rows.map((r) => ({ ...r, stickyCount: r.stickyCount?.length ?? 0 })));
}

export type DoneGram = Awaited<ReturnType<typeof getDoneGrams>>[number];

/** Completed Grams only: the Researcher never sees a Gram that isn't done. */
export async function getDoneGrams(projectId: string) {
  return db
    .select({
      gramId: grams.id,
      userId: users.id,
      displayName: users.displayName,
      colorIndex: participants.colorIndex,
      startLabel: grams.startLabel,
      stickies: grams.stickies,
      curveOn: grams.curveOn,
      pinsOnly: grams.pinsOnly,
      stickyColors: grams.stickyColors,
      doneAt: grams.doneAt,
    })
    .from(grams)
    .innerJoin(users, eq(users.id, grams.userId))
    .innerJoin(participants, and(eq(participants.projectId, grams.projectId), eq(participants.userId, grams.userId)))
    .where(and(eq(grams.projectId, projectId), eq(grams.status, "done")))
    .orderBy(asc(participants.joinedAt));
}

// ---------- Invite ----------

export async function getProjectByInvite(token: string) {
  const [row] = await db
    .select({ project: projects, researcherName: users.displayName })
    .from(projects)
    .innerJoin(users, eq(users.id, projects.researcherId))
    .where(eq(projects.inviteToken, token))
    .limit(1);
  return row ?? null;
}

/** Adds the Interviewee to the Project (idempotent) and gives them an empty Gram. */
export async function joinProject(projectId: string, userId: string) {
  await db.transaction(async (tx) => {
    const existing = await tx
      .select({ id: participants.id })
      .from(participants)
      .where(and(eq(participants.projectId, projectId), eq(participants.userId, userId)))
      .limit(1);
    if (existing.length) return;
    const count = await tx.$count(participants, eq(participants.projectId, projectId));
    await tx.insert(participants).values({ projectId, userId, colorIndex: count, consentedAt: new Date() });
    await tx.insert(grams).values({ projectId, userId }).onConflictDoNothing();
  });
}

// ---------- Interviewee ----------

export async function listMyProjects(userId: string) {
  return db
    .select({ projectId: projects.id, name: projects.name, status: grams.status, updatedAt: grams.updatedAt })
    .from(participants)
    .innerJoin(projects, eq(projects.id, participants.projectId))
    .leftJoin(grams, and(eq(grams.projectId, participants.projectId), eq(grams.userId, participants.userId)))
    .where(eq(participants.userId, userId))
    .orderBy(desc(participants.joinedAt));
}

/** The Interviewee's own Gram in a Project they joined; otherwise a 404. */
export async function getMyGram(projectId: string, userId: string) {
  if (!isUuid(projectId)) notFound();
  const [row] = await db
    .select({ project: projects, participant: participants, researcherName: users.displayName })
    .from(participants)
    .innerJoin(projects, eq(projects.id, participants.projectId))
    .innerJoin(users, eq(users.id, projects.researcherId))
    .where(and(eq(participants.projectId, projectId), eq(participants.userId, userId)))
    .limit(1);
  if (!row) notFound();
  await db.insert(grams).values({ projectId, userId }).onConflictDoNothing();
  const [gram] = await db
    .select()
    .from(grams)
    .where(and(eq(grams.projectId, projectId), eq(grams.userId, userId)))
    .limit(1);
  return { ...row, gram };
}
