import { expect, test, type Browser } from "@playwright/test";

// The Researcher can send a finished Gram back to be changed, remove someone who joined in
// error, and delete the whole Project before its 30 days are up.

const shots = "test-results/screens";

// An Interviewee joins through the invite, saves a Gram and presses "I'm done", all over the API.
async function finishGram(browser: Browser, invite: string, username: string, name: string) {
  const req = (await browser.newContext()).request;
  const token = invite.split("/invite/")[1];
  const join = await req.post(`/api/invite/${token}/new`, {
    data: { displayName: name, username, password: "ctl-pass-1", confirm: "ctl-pass-1", consent: true },
  });
  expect(join.ok()).toBe(true);
  const projectId = (await join.json()).redirect.split("/g/")[1];
  const stickies = [0.1, 0.5, 0.9].map((u, k) =>
    ({ id: `s${k}`, u, v: k === 1 ? -0.5 : 0.5, text: `Moment ${k}`, w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1 }));
  expect((await req.put(`/api/grams/${projectId}`, { data: { startLabel: "Start", stickies, curveOn: true, pinsOnly: false } })).ok()).toBe(true);
  expect((await req.post(`/api/my/projects/${projectId}/done`, { data: {} })).ok()).toBe(true);
  return { req, projectId };
}

const signIn = (browser: Browser, username: string) =>
  browser.newContext().then((c) => c.request.post("/api/sign-in", { data: { username, password: "ctl-pass-1" } }));

test("The Researcher reopens a Gram, removes someone, and deletes the Project early", async ({ browser }) => {
  const r = await (await browser.newContext()).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Control Researcher");
  await r.getByLabel("Choose a username").fill("ctl-r1");
  await r.getByLabel("Choose a password").fill("ctl-pass-1");
  await r.getByLabel("Password again").fill("ctl-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill("Control Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  const ana = await finishGram(browser, invite, "ctl-ana", "Ana");
  await finishGram(browser, invite, "ctl-oops", "Oops");
  const cal = await finishGram(browser, invite, "ctl-cal", "Cal");
  await r.reload();
  const row = (name: string) => r.getByRole("row", { name: new RegExp(`^${name}`) });
  await expect(row("Ana")).toContainText("Done · view");

  // Reopen: asks first, then the Gram is back with Ana to change, and hidden from the Researcher
  await row("Ana").getByRole("button", { name: "Reopen…" }).click();
  await expect(row("Ana")).toContainText("Send Ana's Gram back to them to change?");
  await r.screenshot({ path: `${shots}/13-project-reopen.png`, fullPage: true });
  await row("Ana").getByRole("button", { name: "Reopen", exact: true }).click();
  await expect(row("Ana")).toContainText("In progress · 3 Stickies");
  await expect(row("Ana").getByRole("button", { name: "Reopen…" })).toHaveCount(0);
  await expect(r.getByRole("link", { name: "Open Overlay (2 done)" })).toBeVisible();
  const mine = await (await ana.req.get(`/api/my/projects/${ana.projectId}`)).json();
  expect(JSON.stringify(mine)).toContain('"status":"draft"');
  // Ana can change it and finish again
  expect((await ana.req.post(`/api/my/projects/${ana.projectId}/done`, { data: {} })).ok()).toBe(true);
  await r.reload();
  await expect(row("Ana")).toContainText("Done · view");

  // Remove someone who joined in error: their Gram and their account go
  await row("Oops").getByRole("button", { name: "Remove…" }).click();
  await expect(row("Oops")).toContainText("Remove Oops from this Project?");
  await row("Oops").getByRole("button", { name: "Remove", exact: true }).click();
  await expect(row("Oops")).toHaveCount(0);
  expect((await signIn(browser, "ctl-oops")).ok()).toBe(false);
  await expect(r.getByRole("link", { name: "Open Overlay (2 done)" })).toBeVisible();

  // Cal keeps a Retrogram, so Cal's account stays when the Project goes
  expect((await cal.req.post("/api/retrograms", { data: { year: new Date().getFullYear() } })).ok()).toBe(true);

  // Delete the Project now: asks first, then it's gone with Ana's account
  await r.getByRole("button", { name: "Delete this Project now…" }).click();
  await expect(r.getByText("Delete this Project and everything in it now, as above?")).toBeVisible();
  await r.screenshot({ path: `${shots}/13b-project-delete-now.png`, fullPage: true });
  await r.getByRole("button", { name: "Delete this Project", exact: true }).click();
  await expect(r.getByRole("status").filter({ hasText: "The Project was deleted" })).toHaveText("The Project was deleted, with everything in it.");
  await expect(r).toHaveURL(/\/r\?project-deleted=1$/);
  await expect(r.getByText("Control Project")).toHaveCount(0);
  expect((await signIn(browser, "ctl-ana")).ok()).toBe(false);
  expect((await signIn(browser, "ctl-cal")).ok()).toBe(true);
  expect((await ana.req.get(`/api/my/projects/${ana.projectId}`)).ok()).toBe(false);
});

test("The Researcher deletes a Project straight from the Projects list", async ({ browser }) => {
  const r = await (await browser.newContext()).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("List Researcher");
  await r.getByLabel("Choose a username").fill("ctl-r2");
  await r.getByLabel("Choose a password").fill("ctl-pass-1");
  await r.getByLabel("Password again").fill("ctl-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await expect(r.getByLabel("Project name")).toBeVisible();
  for (const name of ["Keep this one", "Delete this one"]) {
    await r.goto("/r");
    await r.getByLabel("Project name").fill(name);
    await r.getByRole("checkbox").check();
    await r.getByRole("button", { name: "Create Project" }).click();
    await expect(r.getByLabel("Invite link")).toBeVisible();
  }
  await r.goto("/r");
  const row = (name: string) => r.getByRole("row", { name: new RegExp(`^${name}`) });
  await row("Delete this one").getByRole("button", { name: "Delete…" }).click();
  await expect(row("Delete this one")).toContainText("Delete \"Delete this one\" and everything in it now? This can't be undone.");
  await r.screenshot({ path: `${shots}/13c-projects-list-delete.png`, fullPage: true });
  // Cancel leaves it be
  await row("Delete this one").getByRole("button", { name: "Cancel" }).click();
  await row("Delete this one").getByRole("button", { name: "Delete…" }).click();
  await row("Delete this one").getByRole("button", { name: "Delete", exact: true }).click();
  await expect(r.getByRole("status").filter({ hasText: "The Project was deleted" })).toBeVisible();
  await expect(row("Delete this one")).toHaveCount(0);
  await expect(row("Keep this one")).toBeVisible();
});
