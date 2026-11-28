import type { Metadata } from "next";
import { JoinExistingForm, JoinNewForm, JoinSignedInForm } from "@/components/AuthForms";
import { TopBar } from "@/components/TopBar";
import { getCurrentUser } from "@/lib/auth/dal";
import { intervieweeConsent } from "@/lib/gram/copy";
import { getProjectByInvite } from "@/lib/data";
import { joinSignedIn, joinWithExistingAccount, joinWithNewAccount } from "../../actions";

export const metadata: Metadata = { title: "Join a Project" };

export default async function InvitePage({ params }: PageProps<"/invite/[token]">) {
  const { token } = await params;
  const [invite, user] = await Promise.all([getProjectByInvite(token), getCurrentUser()]);

  if (!invite) {
    return (
      <>
        <TopBar user={user} />
        <main className="page narrow">
          <div className="card">
            <h1>This invite link doesn&apos;t work</h1>
            <p>It may have been replaced with a new one. Ask your Researcher to send you the current link.</p>
          </div>
        </main>
      </>
    );
  }

  const { project, researcherName } = invite;
  const consent = intervieweeConsent(project.name, researcherName);

  return (
    <>
      <TopBar user={user} />
      <main className="page narrow">
        <div className="card">
          <p className="small muted">{researcherName} has invited you to</p>
          <h1>{project.name}</h1>
          <p>
            You&apos;ll make an emotional seismogram, a Gram: a chart of how you felt over time, with a note for each moment
            that stood out. Take your time. It saves as you go, so you can come back to it.
          </p>
          <p className="notice">You&apos;ll need a laptop or desktop computer to fill in your Gram.</p>
        </div>

        {user?.role === "researcher" ? (
          <div className="card">
            <p>You&apos;re signed in as a Researcher. Sign out first to join as an Interviewee.</p>
          </div>
        ) : user ? (
          <div className="card">
            <h2>Join</h2>
            <JoinSignedInForm action={joinSignedIn.bind(null, token)} consent={consent} name={user.displayName} />
          </div>
        ) : (
          <>
            <div className="card">
              <h2>Create your account</h2>
              <JoinNewForm action={joinWithNewAccount.bind(null, token)} consent={consent} />
            </div>
            <div className="card">
              <h2>Already have an Emogram account?</h2>
              <JoinExistingForm action={joinWithExistingAccount.bind(null, token)} consent={consent} />
            </div>
          </>
        )}
      </main>
    </>
  );
}
