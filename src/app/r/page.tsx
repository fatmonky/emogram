import type { Metadata } from "next";
import Link from "next/link";
import { ProjectForm } from "@/components/ResearcherControls";
import { SmallScreenNote, TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { listProjects } from "@/lib/data";
import { createProject } from "./actions";

export const metadata: Metadata = { title: "Projects" };

export default async function ResearcherHome() {
  const user = await requireUser("researcher");
  const projects = await listProjects(user.id);
  return (
    <>
      <TopBar user={user} />
      <main className="page">
        <SmallScreenNote />
        <h1>Your Projects</h1>
        {projects.length ? (
          <div className="card">
            <div className="tablewrap">
              <table>
                <thead><tr><th>Project</th><th>Created</th></tr></thead>
                <tbody>
                  {projects.map((p) => (
                    <tr key={p.id}>
                      <td><Link href={`/r/p/${p.id}`}>{p.name}</Link></td>
                      <td className="small muted">{p.createdAt.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" })}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        ) : (
          <p className="muted">No Projects yet. Create one below, then send its invite link to your Interviewees.</p>
        )}
        <div className="card" style={{ maxWidth: 720 }}>
          <h2>New Project</h2>
          <ProjectForm action={createProject} isNew />
        </div>
      </main>
    </>
  );
}
