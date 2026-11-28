import type { Metadata } from "next";
import { GramEditor } from "@/components/gram/GramEditor";
import { LaptopOnly, TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { getMyGram } from "@/lib/data";

export const metadata: Metadata = { title: "Your Gram" };

export default async function GramPage({ params }: PageProps<"/g/[projectId]">) {
  const { projectId } = await params;
  const user = await requireUser("interviewee");
  const { project, participant, gram, researcherName } = await getMyGram(projectId, user.id);
  return (
    <>
      <TopBar user={user} />
      <LaptopOnly>
        <main className="page">
          <GramEditor
            projectId={project.id}
            projectName={project.name}
            researcherName={researcherName}
            primer={project.primer}
            initial={{ startLabel: gram.startLabel, stickies: gram.stickies, curveOn: gram.curveOn, pinsOnly: gram.pinsOnly }}
            initialStatus={gram.status}
            showWalkthrough={!participant.walkthroughSeenAt}
          />
        </main>
      </LaptopOnly>
    </>
  );
}
