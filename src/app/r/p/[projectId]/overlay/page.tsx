import type { Metadata } from "next";
import Link from "next/link";
import { Overlay } from "@/components/Overlay";
import { SmallScreenNote, TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { getDoneGrams, getOwnedProject } from "@/lib/data";

export const metadata: Metadata = { title: "Overlay" };

export default async function OverlayPage({ params }: PageProps<"/r/p/[projectId]/overlay">) {
  const { projectId } = await params;
  const user = await requireUser("researcher");
  const project = await getOwnedProject(projectId, user.id);
  const grams = await getDoneGrams(project.id);
  return (
    <>
      <TopBar user={user} />
      <main className="page">
        <SmallScreenNote />
        <div className="row"><Link href={`/r/p/${project.id}`} className="small">← {project.name}</Link></div>
        <h1>Overlay</h1>
        <p className="muted small">Every completed Gram, the same width: each runs from that person&apos;s own start (left) to now (right).</p>
        <Overlay projectId={project.id} projectName={project.name} primer={project.primer} grams={grams} />
      </main>
    </>
  );
}
