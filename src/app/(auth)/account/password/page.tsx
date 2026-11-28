import type { Metadata } from "next";
import { PasswordForm } from "@/components/AuthForms";
import { TopBar } from "@/components/TopBar";
import { requireUser } from "@/lib/auth/dal";
import { changePassword } from "../../actions";

export const metadata: Metadata = { title: "Password" };

export default async function PasswordPage() {
  const user = await requireUser(undefined, { allowTemporaryPassword: true });
  return (
    <>
      <TopBar user={user} />
      <main className="page narrow">
        <div className="card">
          <h1>{user.mustChangePassword ? "Choose your own password" : "Change your password"}</h1>
          {user.mustChangePassword && (
            <p className="notice">You signed in with a temporary password. Choose your own to carry on.</p>
          )}
          <PasswordForm action={changePassword} temporary={user.mustChangePassword} />
        </div>
      </main>
    </>
  );
}
