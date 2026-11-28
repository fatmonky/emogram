import Link from "next/link";
import { signOut } from "@/app/(auth)/actions";
import type { CurrentUser } from "@/lib/auth/dal";

export function TopBar({ user }: { user: CurrentUser | null }) {
  return (
    <header className="topbar">
      <Link href="/" className="brand">Emogram</Link>
      {user && (
        <div className="who">
          <span>
            {user.displayName} <span className="small">({user.role === "researcher" ? "Researcher" : "Interviewee"})</span>
          </span>
          <Link href="/account/password" className="btn quiet small">Password</Link>
          <form action={signOut}>
            <button className="btn small">Sign out</button>
          </form>
        </div>
      )}
    </header>
  );
}

/** Interviewees fill in their Gram on a laptop or desktop only. */
export function LaptopOnly({ children, inviteUrl }: { children: React.ReactNode; inviteUrl?: string }) {
  return (
    <>
      <div className="laptop-block page narrow" style={{ paddingTop: 24 }}>
        <div className="card">
          <h2>Please use a laptop or desktop</h2>
          <p>Emogram needs a bigger screen so you have room to place and read your Stickies. Open this page on a laptop or desktop computer to carry on.</p>
          {inviteUrl && <p className="small muted">Link to open: <span className="mono">{inviteUrl}</span></p>}
        </div>
      </div>
      <div className="laptop-only">{children}</div>
    </>
  );
}

export function SmallScreenNote() {
  return (
    <p className="small-screen-note notice warn">
      You&apos;re on a small screen. You can look around, but the Overlay and Grams are easier to read on a laptop.
    </p>
  );
}
