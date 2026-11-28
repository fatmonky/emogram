import type { Metadata } from "next";
import Link from "next/link";
import { redirect } from "next/navigation";
import { TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { listMyProjects } from "@/lib/data";

export const metadata: Metadata = { title: "Your Grams" };

export default async function IntervieweeHome({ searchParams }: PageProps<"/g">) {
  const user = await requireUser("interviewee");
  const [projects, sp] = await Promise.all([listMyProjects(user.id), searchParams]);
  const left = sp.left === "1";
  if (projects.length === 1 && !left) redirect(`/g/${projects[0].projectId}`);
  return (
    <>
      <TopBar user={user} />
      <main className="page narrow">
        {left && <p className="notice" role="status">Your Gram was deleted and you&apos;ve left the Project.</p>}
        <h1>Your Grams</h1>
        {projects.length === 0 ? (
          <p className="muted">You&apos;re not in any Projects. To join one, open the invite link your Researcher sent you.</p>
        ) : (
          <div className="card">
            <ul className="plain">
              {projects.map((p) => (
                <li key={p.projectId}>
                  <Link href={`/g/${p.projectId}`}>{p.name}</Link>{" "}
                  <span className={`pill${p.status === "done" ? " done" : ""}`}>{p.status === "done" ? "Done" : "In progress"}</span>
                </li>
              ))}
            </ul>
          </div>
        )}
      </main>
    </>
  );
}
