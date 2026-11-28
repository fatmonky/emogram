import { and, eq } from "drizzle-orm";
import { db, schema } from "@/db";
import { getCurrentUser } from "@/lib/auth/dal";
import { GramDocSchema } from "@/lib/gram/types";

/** Autosave: replaces the signed-in Interviewee's own Gram in this Project. */
export async function PUT(req: Request, ctx: RouteContext<"/api/grams/[projectId]">) {
  const { projectId } = await ctx.params;
  const user = await getCurrentUser();
  if (!user || user.role !== "interviewee" || user.mustChangePassword)
    return Response.json({ error: "Sign in again to keep saving." }, { status: 401 });

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return Response.json({ error: "That save couldn't be read." }, { status: 400 });
  }
  const parsed = GramDocSchema.safeParse(body);
  if (!parsed.success) return Response.json({ error: "That save had something unexpected in it." }, { status: 400 });

  const where = and(eq(schema.grams.projectId, projectId), eq(schema.grams.userId, user.id), eq(schema.grams.status, "draft"));
  const updated = await db
    .update(schema.grams)
    .set({ ...parsed.data, updatedAt: new Date() })
    .where(where)
    .returning({ id: schema.grams.id })
    .catch(() => []);
  if (!updated.length)
    return Response.json({ error: "This Gram is marked done or isn't yours. Reopen it to edit." }, { status: 409 });
  return Response.json({ ok: true });
}
