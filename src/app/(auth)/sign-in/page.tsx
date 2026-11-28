import type { Metadata } from "next";
import { redirect } from "next/navigation";
import { SignInForm } from "@/components/AuthForms";
import { TopBar } from "@/components/TopBar";
import { getCurrentUser, homeFor } from "@/lib/auth/dal";
import { signIn } from "../actions";

export const metadata: Metadata = { title: "Sign in" };

export default async function SignInPage() {
  const user = await getCurrentUser();
  if (user) redirect(homeFor(user));
  return (
    <>
      <TopBar user={null} />
      <main className="page narrow">
        <div className="card">
          <h1>Sign in</h1>
          <SignInForm action={signIn} />
          <p className="small muted">
            New here? Use the invite link your Researcher sent you. Forgotten your password? Ask your Researcher to reset it.
          </p>
        </div>
      </main>
    </>
  );
}
