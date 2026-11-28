import type { Metadata } from "next";
import Link from "next/link";
import { headers } from "next/headers";
import { CopyField, DeleteGramButton, ProjectForm, ReplaceInviteButton, ResetPasswordButton } from "@/components/ResearcherControls";
import { SmallScreenNote, TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { colorFor } from "@/lib/gram/palette";
import { getOwnedProject, listParticipants } from "@/lib/data";
import { deleteParticipantGram, replaceInviteLink, resetPassword, updateProject } from "../../actions";

export const metadata: Metadata = { title: "Project" };

async function appOrigin() {
  if (process.env.APP_URL) return process.env.APP_URL.replace(/\/$/, "");
  const h = await headers();
  return `${h.get("x-forwarded-proto") ?? "http"}://${h.get("host")}`;
}

const when = (d: Date | null) =>
  d ? d.toLocaleString("en-GB", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" }) : "—";

export default async function ProjectPage({ params }: PageProps<"/r/p/[projectId]">) {
  const { projectId } = await params;
  const user = await requireUser("researcher");
  const project = await getOwnedProject(projectId, user.id);
  const [people, origin] = await Promise.all([listParticipants(project.id), appOrigin()]);
  const done = people.filter((p) => p.status === "done").length;

  return (
    <>
      <TopBar user={user} />
      <main className="page">
        <SmallScreenNote />
        <div className="row">
          <Link href="/r" className="small">← Projects</Link>
        </div>
        <div className="row">
          <h1>{project.name}</h1>
          <span className="spacer" />
          <Link className="btn primary" href={`/r/p/${project.id}/overlay`}>Open Overlay ({done} done)</Link>
        </div>

        <div className="card">
          <h2>Invite link</h2>
          <p className="small muted">Send this to your Interviewees. Each one creates their own account and sees only their own Gram.</p>
          <CopyField value={`${origin}/invite/${project.inviteToken}`} label="Invite link" />
          <div><ReplaceInviteButton action={replaceInviteLink.bind(null, project.id)} /></div>
        </div>

        <div className="card">
          <h2>Interviewees</h2>
          {people.length === 0 ? (
            <p className="muted">Nobody has joined yet.</p>
          ) : (
            <div className="tablewrap">
              <table>
                <thead>
                  <tr><th>Name</th><th>Username</th><th>Gram</th><th>Last change</th><th /></tr>
                </thead>
                <tbody>
                  {people.map((p) => (
                    <tr key={p.participantId}>
                      <td><span className="swatch" style={{ "--c": colorFor(p.colorIndex) } as React.CSSProperties} />{p.displayName}</td>
                      <td className="mono small">{p.username}</td>
                      <td>
                        {p.status === "done" ? (
                          <Link href={`/r/p/${project.id}/gram/${p.gramId}`} className="pill done">Done · view</Link>
                        ) : (
                          <span className="pill">{p.stickyCount ? `In progress · ${p.stickyCount} Stickies` : "Not started"}</span>
                        )}
                      </td>
                      <td className="small muted">{when(p.status === "done" ? p.doneAt : p.updatedAt)}</td>
                      <td>
                        <div className="row" style={{ justifyContent: "flex-end" }}>
                          <ResetPasswordButton action={resetPassword.bind(null, project.id, p.userId)} name={p.displayName} />
                          <DeleteGramButton action={deleteParticipantGram.bind(null, project.id, p.userId)} name={p.displayName} />
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <p className="small muted">You see a Gram only after its Interviewee presses &quot;I&apos;m done&quot;. If they reopen it, it&apos;s hidden again until they finish.</p>
        </div>

        <div className="card" style={{ maxWidth: 720 }}>
          <h2>Name and Primer</h2>
          <ProjectForm action={updateProject.bind(null, project.id)} initial={{ name: project.name, primer: project.primer }} />
        </div>
      </main>
    </>
  );
}
