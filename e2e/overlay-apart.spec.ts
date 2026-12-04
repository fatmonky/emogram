import { expect, test, type Browser } from "@playwright/test";

// The Overlay stripes the places where feelings are furthest apart, and the export keeps the stripes.

const shots = "test-results/screens";

const sticky = (id: string, u: number, v: number, text: string) =>
  ({ id, u, v, text, w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1 });

// An Interviewee joins through the invite, saves a Gram and presses "I'm done", all over the API.
async function finishGram(browser: Browser, invite: string, username: string, name: string, stickies: object[]) {
  const req = (await browser.newContext()).request;
  const token = invite.split("/invite/")[1];
  const join = await req.post(`/api/invite/${token}/new`, {
    data: { displayName: name, username, password: "apart-pass-1", confirm: "apart-pass-1", consent: true },
  });
  expect(join.ok()).toBe(true);
  const projectId = (await join.json()).redirect.split("/g/")[1];
  const save = await req.put(`/api/grams/${projectId}`, {
    data: { startLabel: "My first day", stickies, curveOn: true, pinsOnly: false },
  });
  expect(save.ok()).toBe(true);
  expect((await req.post(`/api/my/projects/${projectId}/done`, { data: {} })).ok()).toBe(true);
}

test("The Overlay stripes where one person is happy and another unhappy", async ({ browser }) => {
  const r = await (await browser.newContext({ acceptDownloads: true })).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Apart Researcher");
  await r.getByLabel("Choose a username").fill("apart-r1");
  await r.getByLabel("Choose a password").fill("apart-pass-1");
  await r.getByLabel("Password again").fill("apart-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill("Apart Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  // Happy then fine, against unhappy then fine: furthest apart near the start.
  await finishGram(browser, invite, "apart-happy", "Hana", [
    sticky("h1", 0.05, 0.8, "Loved the team from day one"), sticky("h2", 0.4, 0.75, "Great onboarding buddy"), sticky("h3", 0.95, 0.1, "Settled"),
  ]);
  await finishGram(browser, invite, "apart-sad", "Sam", [
    sticky("s1", 0.05, -0.8, "Nobody told me where to sit"), sticky("s2", 0.4, -0.7, "Still no laptop"), sticky("s3", 0.95, 0.05, "Settled"),
  ]);

  await r.goto(r.url() + "/overlay");
  await expect(r.getByRole("button", { name: "Hana", exact: true })).toBeVisible();
  await expect(r.locator(".board-svg rect.apart").first()).toBeVisible();
  await expect(r.getByRole("heading", { name: "1 area close together, 1 furthest apart" })).toBeVisible();
  await r.screenshot({ path: `${shots}/10-overlay-apart.png`, fullPage: true });

  // Click the stripes, between the two curves: highest feeling first
  const stripe = (await r.locator(".board-svg rect.apart").nth(8).boundingBox())!;
  await r.mouse.click(stripe.x + stripe.width / 2, stripe.y + stripe.height / 2);
  const panel = r.locator(".ov-panel");
  await expect(panel.getByRole("heading")).toHaveText("Furthest apart: 2 of 2 people");
  await expect(panel.locator(".who strong")).toHaveText(["Hana", "Sam"]);
  await expect(panel).toContainText("Nobody told me where to sit");
  await expect(panel).toContainText("apart, out of 2");
  await r.screenshot({ path: `${shots}/10b-overlay-apart-open.png`, fullPage: true });
  await panel.getByRole("button", { name: "Close" }).click();

  // Turning the stripes off leaves no far-apart place
  const stripes = r.getByLabel("Stripe the 3 places feelings are furthest apart");
  await stripes.uncheck();
  await expect(r.locator(".board-svg rect.apart")).toHaveCount(0);
  await stripes.check();

  // The export has the stripes, and lists the area with each person's Stickies
  await r.getByRole("button", { name: "Export" }).click();
  await r.getByRole("radio", { name: "SVG" }).check();
  const dl = r.waitForEvent("download");
  await r.getByRole("button", { name: "Save file" }).click();
  const fs = await import("node:fs/promises");
  const svg = await fs.readFile((await (await dl).path())!, "utf8");
  expect(svg).toContain("url(#apart-hatch)");
  expect(svg).toContain("Furthest apart: 2 of 2 people");
  expect(svg).toContain("Nobody told me where to sit");
  expect(svg).toContain("Purple stripes: the 3 places feelings are furthest apart");
  await r.getByRole("radio", { name: "PNG" }).check();
  await r.screenshot({ path: `${shots}/10c-overlay-apart-export.png` });
});
