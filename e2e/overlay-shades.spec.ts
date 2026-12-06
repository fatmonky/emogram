import { expect, test, type Browser } from "@playwright/test";

// The Researcher can shade every peak green and every trough red in the Overlay, and export them.

const shots = "test-results/screens";

const sticky = (id: string, u: number, v: number, text: string) =>
  ({ id, u, v, text, w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1 });

// An Interviewee joins through the invite, saves a Gram and presses "I'm done", all over the API.
async function finishGram(browser: Browser, invite: string, username: string, name: string, stickies: object[]) {
  const req = (await browser.newContext()).request;
  const token = invite.split("/invite/")[1];
  const join = await req.post(`/api/invite/${token}/new`, {
    data: { displayName: name, username, password: "shade-pass-1", confirm: "shade-pass-1", consent: true },
  });
  expect(join.ok()).toBe(true);
  const projectId = (await join.json()).redirect.split("/g/")[1];
  const save = await req.put(`/api/grams/${projectId}`, {
    data: { startLabel: "My first day", stickies, curveOn: true, pinsOnly: false },
  });
  expect(save.ok()).toBe(true);
  expect((await req.post(`/api/my/projects/${projectId}/done`, { data: {} })).ok()).toBe(true);
}

test("The Overlay shades everyone's peaks and troughs", async ({ browser }) => {
  const r = await (await browser.newContext({ acceptDownloads: true })).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Shade Researcher");
  await r.getByLabel("Choose a username").fill("shade-r1");
  await r.getByLabel("Choose a password").fill("shade-pass-1");
  await r.getByLabel("Password again").fill("shade-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill("Shade Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  // Two early peaks and two later troughs, at different times
  await finishGram(browser, invite, "shade-a", "Ana", [
    sticky("a1", 0.05, 0, "Started"), sticky("a2", 0.25, 0.8, "Great first project"), sticky("a3", 0.5, 0, "Routine"),
    sticky("a4", 0.7, -0.7, "Reorg"), sticky("a5", 0.95, 0.1, "Settled"),
  ]);
  await finishGram(browser, invite, "shade-b", "Ben", [
    sticky("b1", 0.05, 0.1, "Started"), sticky("b2", 0.35, 0.6, "Promoted"), sticky("b3", 0.55, 0, "Quiet"),
    sticky("b4", 0.8, -0.9, "Lost a big client"), sticky("b5", 0.95, 0, "Recovering"),
  ]);

  await r.goto(r.url() + "/overlay");
  await expect(r.getByRole("button", { name: "Ana", exact: true })).toBeVisible();

  // Off at first
  await expect(r.locator(".board-svg .shade")).toHaveCount(0);
  await r.getByLabel("Shade the peaks").check();
  await expect(r.locator(".board-svg .shade.peak")).toHaveCount(1);
  await expect(r.locator(".board-svg .shade.trough")).toHaveCount(0);
  await r.getByLabel("Shade the troughs").check();
  await expect(r.locator(".board-svg .shade.trough")).toHaveCount(1);

  // The peak shade sits above the troughs' shade, and earlier
  const peak = (await r.locator(".board-svg .shade.peak").boundingBox())!;
  const trough = (await r.locator(".board-svg .shade.trough").boundingBox())!;
  expect(peak.y + peak.height).toBeLessThan(trough.y);
  expect(peak.x).toBeLessThan(trough.x);
  await r.screenshot({ path: `${shots}/12-overlay-shades.png`, fullPage: true });

  // Switching Ben off leaves only Ana's peak and trough
  await r.getByRole("button", { name: "Ben", exact: true }).click();
  const anaPeak = (await r.locator(".board-svg .shade.peak").boundingBox())!;
  expect(anaPeak.width).toBeLessThan(peak.width);
  await r.getByRole("button", { name: "Ben", exact: true }).click();

  // The export has both shades
  await r.getByRole("button", { name: "Export" }).click();
  await r.getByRole("radio", { name: "SVG" }).check();
  const dl = r.waitForEvent("download");
  await r.getByRole("button", { name: "Save file" }).click();
  const fs = await import("node:fs/promises");
  const svg = await fs.readFile((await (await dl).path())!, "utf8");
  expect(svg).toContain('fill="#16a34a"');
  expect(svg).toContain('fill="#dc2626"');
  expect(svg).toContain("Green: every peak · Red: every trough");
  await r.getByRole("radio", { name: "PNG" }).check();
  await r.screenshot({ path: `${shots}/12b-overlay-shades-export.png` });
});
