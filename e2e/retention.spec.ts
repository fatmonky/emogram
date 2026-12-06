import { execFileSync } from "node:child_process";
import { expect, test, type Page } from "@playwright/test";
import { Client } from "pg";

// Every Project is deleted 30 days after it's created or last reset; everyone sees the countdown.

async function sql(text: string, params: unknown[] = []) {
  const db = new Client({ connectionString: process.env.TEST_DATABASE_URL });
  await db.connect();
  try {
    return (await db.query(text, params)).rows;
  } finally {
    await db.end();
  }
}

const setExpiry = (name: string, interval: string) =>
  sql(`update projects set expires_at = now() + interval '${interval}' where name = $1`, [name]);

async function signUp(page: Page, username: string, name: string) {
  await page.goto("/sign-up");
  await page.getByLabel("Your name").fill(name);
  await page.getByLabel("Choose a username").fill(username);
  await page.getByLabel("Choose a password").fill("retention-pass-1");
  await page.getByLabel("Password again").fill("retention-pass-1");
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page.getByRole("heading", { name: "Your Projects" })).toBeVisible();
}

test("A Project counts down to its deletion, can be reset, and is deleted when it runs out", async ({ browser }) => {
  const project = "Retention check";
  const r = await (await browser.newContext()).newPage();
  await signUp(r, "retention-r", "Retention Researcher");

  // Creating a Project says it will be deleted, and starts at 30 days
  await expect(r.getByText("Everything in a Project is deleted automatically 30 days after you create it.")).toBeVisible();
  await r.getByLabel("Project name").fill(project);
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const card = r.getByRole("region", { name: "Automatic deletion" });
  await expect(card.locator(".days")).toHaveText("30");
  const projectUrl = r.url();
  const inviteUrl = await r.getByLabel("Invite link").inputValue();

  // Two days left: the countdown shows it, and warns
  await setExpiry(project, "2 days");
  await r.reload();
  await expect(card.locator(".days")).toHaveText("2");
  await expect(card.locator(".countdown")).toHaveClass(/soon/);
  await r.getByRole("banner").getByRole("link", { name: "Home" }).click();
  await expect(r.getByRole("row", { name: new RegExp(project) })).toContainText("Deleted in 2 days");

  // Reset: back to 30 days from now
  await r.goto(projectUrl);
  await r.getByRole("button", { name: "Reset to 30 days" }).click();
  await expect(card.locator(".days")).toHaveText("30");
  await expect(r.getByRole("status")).toContainText("Done: now deleted on");
  const [{ days }] = await sql("select round(extract(epoch from expires_at - now()) / 86400)::int as days from projects where name = $1", [project]);
  expect(days).toBe(30);

  // An Interviewee is told the date before joining, and sees the countdown on their Gram
  const i = await (await browser.newContext()).newPage();
  await i.goto(inviteUrl);
  await expect(i.getByText(/Everything in this Project, including your Gram, is deleted automatically on \d+ \w+ \d{4}/).first()).toBeVisible();
  await i.getByLabel("Your name").fill("Retention Interviewee");
  await i.getByLabel("Choose a username").fill("retention-i");
  await i.getByLabel("Choose a password").fill("retention-pass-1");
  await i.getByLabel("Password again").fill("retention-pass-1");
  await i.locator("form").filter({ hasText: "Create account and join" }).getByRole("checkbox").check();
  await i.getByRole("button", { name: "Create account and join" }).click();
  await expect(i.locator(".primer .expiry")).toContainText("This Project and your Gram are deleted in 30 days");

  // Once it runs out, it's gone for everyone at once, before the clean-up runs
  await setExpiry(project, "-1 minute");
  await r.reload();
  await expect(r.getByRole("heading", { name: "Not found" })).toBeVisible();
  await r.goto("/r");
  await expect(r.getByText(project)).toHaveCount(0);
  await i.goto(inviteUrl);
  await expect(i.getByRole("heading", { name: "This invite link doesn't work" })).toBeVisible();

  // The clean-up deletes the Project, its Grams, and the Interviewee's account
  const out = execFileSync("java", ["-jar", "target/emogram.jar", "delete-expired"], {
    env: { ...process.env, DATABASE_URL: process.env.TEST_DATABASE_URL },
  }).toString();
  expect(out).toContain("Deleted 1 expired Project(s), 0 Retrogram(s) and 1 Interviewee account(s).");
  expect(await sql("select 1 from projects where name = $1", [project])).toHaveLength(0);
  expect(await sql("select username from users where username in ('retention-i', 'retention-r')")).toEqual([{ username: "retention-r" }]);
});
