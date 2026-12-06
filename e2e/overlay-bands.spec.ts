import { expect, test, type Browser } from "@playwright/test";

// The Researcher can band everyone's highest moment in green and lowest in red, click a band to
// read the Sticky each person left there, and export it.

const shots = "test-results/screens";

const sticky = (id: string, u: number, v: number, text: string) =>
  ({ id, u, v, text, w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1 });

// An Interviewee joins through the invite, saves a Gram and presses "I'm done", all over the API.
async function finishGram(browser: Browser, invite: string, username: string, name: string, stickies: object[]) {
  const req = (await browser.newContext()).request;
  const token = invite.split("/invite/")[1];
  const join = await req.post(`/api/invite/${token}/new`, {
    data: { displayName: name, username, password: "band-pass-1", confirm: "band-pass-1", consent: true },
  });
  expect(join.ok()).toBe(true);
  const projectId = (await join.json()).redirect.split("/g/")[1];
  const save = await req.put(`/api/grams/${projectId}`, {
    data: { startLabel: "My first day", stickies, curveOn: true, pinsOnly: false },
  });
  expect(save.ok()).toBe(true);
  expect((await req.post(`/api/my/projects/${projectId}/done`, { data: {} })).ok()).toBe(true);
}

test("The Overlay bands everyone's highest and lowest moments, with their Stickies", async ({ browser }) => {
  const r = await (await browser.newContext({ acceptDownloads: true })).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Band Researcher");
  await r.getByLabel("Choose a username").fill("band-r1");
  await r.getByLabel("Choose a password").fill("band-pass-1");
  await r.getByLabel("Password again").fill("band-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill("Band Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  await finishGram(browser, invite, "band-a", "Ana", [
    sticky("a1", 0.05, 0, "Started"), sticky("a2", 0.25, 0.8, "Great first project"), sticky("a3", 0.5, 0, "Routine"),
    sticky("a4", 0.7, -0.7, "Reorg"), sticky("a5", 0.95, 0.1, "Settled"),
  ]);
  await finishGram(browser, invite, "band-b", "Ben", [
    sticky("b1", 0.05, 0.1, "Started"), sticky("b2", 0.35, 0.6, "Promoted"), sticky("b3", 0.55, 0, "Quiet"),
    sticky("b4", 0.8, -0.9, "Lost a big client"), sticky("b5", 0.95, 0, "Recovering"),
  ]);

  await r.goto(r.url() + "/overlay");
  await expect(r.getByRole("button", { name: "Ana", exact: true })).toBeVisible();

  // Off at first; each box adds one band across the whole chart
  await expect(r.locator(".board-svg rect.peaks, .board-svg rect.troughs")).toHaveCount(0);
  await r.getByLabel("Band everyone's highest point").check();
  await r.getByLabel("Band everyone's lowest point").check();
  const peaks = r.locator(".board-svg rect.peaks");
  const troughs = r.locator(".board-svg rect.troughs");
  expect((await peaks.count()) % 48).toBe(0);
  expect(await peaks.count()).toBeGreaterThan(0);
  const top = (await peaks.first().boundingBox())!;
  const bottom = (await troughs.last().boundingBox())!;
  expect(top.y).toBeLessThan(bottom.y);
  await expect(r.getByRole("heading", { name: /highest and lowest points$/ })).toBeVisible();
  await r.screenshot({ path: `${shots}/12-overlay-bands.png`, fullPage: true });

  // Click the green band, away from the curves: each person's highest moment, highest first
  const panel = r.locator(".ov-panel");
  const greenCell = (await peaks.last().boundingBox())!;
  await r.mouse.click(greenCell.x + greenCell.width / 2, greenCell.y + greenCell.height / 2);
  await expect(panel.getByRole("heading")).toHaveText("Highest points: 2 of 2 people");
  await expect(panel.locator(".who strong")).toHaveText(["Ana", "Ben"]);
  await expect(panel.locator(".who")).toHaveText([/Ana\s*\+0\.80.*Great first project/s, /Ben\s*\+0\.60.*Promoted/s]);
  await r.screenshot({ path: `${shots}/12b-overlay-bands-open.png`, fullPage: true });
  await panel.getByRole("button", { name: "Close" }).click();

  // The red band: lowest first
  const redCell = (await troughs.last().boundingBox())!;
  await r.mouse.click(redCell.x + redCell.width / 2, redCell.y + redCell.height / 2);
  await expect(panel.getByRole("heading")).toHaveText("Lowest points: 2 of 2 people");
  await expect(panel.locator(".who strong")).toHaveText(["Ben", "Ana"]);
  await expect(panel).toContainText("Lost a big client");
  await expect(panel).toContainText("Reorg");
  await panel.getByRole("button", { name: "Close" }).click();

  // The export has both bands, numbered, with each person's Sticky
  await r.getByRole("button", { name: "Export" }).click();
  await r.getByRole("radio", { name: "SVG" }).check();
  const dl = r.waitForEvent("download");
  await r.getByRole("button", { name: "Save file" }).click();
  const fs = await import("node:fs/promises");
  const svg = await fs.readFile((await (await dl).path())!, "utf8");
  for (const text of ["url(#peaks-hatch)", "url(#troughs-hatch)", "Highest points: 2 of 2 people", "Lowest points: 2 of 2 people",
    "Great first project", "Lost a big client", "Green band: each person"]) {
    expect(svg).toContain(text);
  }
  // Numbered and listed highs first, then lows, then furthest apart, then where people feel alike
  const at = (text: string) => svg.indexOf(text);
  expect(at("Highest points: 2 of 2 people")).toBeLessThan(at("Lowest points: 2 of 2 people"));
  expect(at("Lowest points: 2 of 2 people")).toBeLessThan(at("Furthest apart: 2 of 2 people"));
  const alike = Math.min(...["A high point", "Around neutral", "A low point"].map(at).filter((i) => i >= 0));
  expect(at("Furthest apart: 2 of 2 people")).toBeLessThan(alike);
  expect(svg).toMatch(/text-anchor="middle">1<\/text><text[^>]*><tspan font-weight="700">Highest points/);
  await r.getByRole("radio", { name: "PNG" }).check();
  await r.screenshot({ path: `${shots}/12c-overlay-bands-export.png` });
});
