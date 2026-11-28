import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { GramView } from "@/components/gram/GramView";
import { SmallScreenNote, TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { colorFor } from "@/lib/gram/palette";
import { getDoneGrams, getOwnedProject } from "@/lib/data";

export const metadata: Metadata = { title: "Gram" };

export default async function GramViewPage({ params }: PageProps<"/r/p/[projectId]/gram/[gramId]">) {
  const { projectId, gramId } = await params;
  const user = await requireUser("researcher");
  const project = await getOwnedProject(projectId, user.id);
  const grams = await getDoneGrams(project.id);
  const index = grams.findIndex((g) => g.gramId === gramId);
  if (index < 0) notFound(); // not in this Project, or not done
  const gram = grams[index];
  return (
    <>
      <TopBar user={user} />
      <main className="page">
        <SmallScreenNote />
        <div className="row small">
          <Link href={`/r/p/${project.id}`}>← {project.name}</Link>
          <Link href={`/r/p/${project.id}/overlay`}>Overlay</Link>
        </div>
        <GramView
          projectId={project.id}
          gramId={gram.gramId}
          stickyColors={gram.stickyColors}
          projectName={project.name}
          primer={project.primer}
          name={gram.displayName}
          anonName={`Interviewee ${index + 1}`}
          color={colorFor(gram.colorIndex)}
          doneAt={gram.doneAt?.toISOString() ?? null}
          doc={{ startLabel: gram.startLabel, stickies: gram.stickies, curveOn: gram.curveOn, pinsOnly: gram.pinsOnly }}
        />
      </main>
    </>
  );
}
