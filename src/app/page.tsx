import Link from "next/link";
import { redirect } from "next/navigation";
import { TopBar } from "@/components/TopBar";
import { getCurrentUser, homeFor } from "@/lib/auth/dal";

export default async function Home() {
  const user = await getCurrentUser();
  if (user) redirect(user.mustChangePassword ? "/account/password" : homeFor(user));
  return (
    <>
      <TopBar user={null} />
      <main className="page narrow">
        <div className="card">
          <h1>Emogram</h1>
          <p>
            Emotional seismograms, filled in at your own pace. Interviewees chart how they felt over time; Researchers
            layer everyone&apos;s Grams to see shared highs and lows.
          </p>
          <p className="muted small">Joining a Project? Open the invite link your Researcher sent you.</p>
          <div className="row"><Link className="btn primary" href="/sign-in">Sign in</Link></div>
        </div>
      </main>
    </>
  );
}
