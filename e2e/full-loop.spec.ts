import { expect, test, type Page } from "@playwright/test";
import { E2E_INTERVIEWEE as I, E2E_RESEARCHER as R } from "./fixtures";

const shots = "test-results/screens";

async function signIn(page: Page, username: string, password: string) {
  await page.goto("/sign-in");
  await page.getByLabel("Username").fill(username);
  await page.getByLabel("Password").fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
  // Wait until signed in, so the next step doesn't cancel the sign-in request.
  await page.waitForURL((url) => url.pathname !== "/sign-in");
}

test("Researcher sets up a Project, an Interviewee fills in a Gram, the Researcher sees the Overlay and exports", async ({ browser }) => {
  // ---- Researcher: first sign-in, change temporary password, create a Project ----
  const rctx = await browser.newContext();
  const r = await rctx.newPage();
  await signIn(r, R.username, R.temporary);
  await expect(r.getByRole("heading", { name: "Choose your own password" })).toBeVisible();
  await r.getByLabel("Temporary password").fill(R.temporary);
  await r.getByLabel("New password", { exact: true }).fill(R.password);
  await r.getByLabel("New password again").fill(R.password);
  await r.getByRole("button", { name: "Save new password" }).click();
  await expect(r.getByRole("heading", { name: "Your Projects" })).toBeVisible();

  await r.getByLabel("Project name").fill("Starting at the agency");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  await expect(r.getByRole("heading", { name: "Starting at the agency" })).toBeVisible();
  const invite = await r.getByLabel("Invite link").inputValue();
  expect(invite).toMatch(/\/invite\/[\w-]+$/);
  await r.screenshot({ path: `${shots}/1-researcher-project.png`, fullPage: true });

  // ---- Interviewee: sign up from the invite ----
  const ictx = await browser.newContext({ acceptDownloads: true });
  const i = await ictx.newPage();
  await i.goto(invite);
  await expect(i.getByRole("heading", { name: "Starting at the agency" })).toBeVisible();
  await i.getByLabel("Your name").fill(I.name);
  await i.getByLabel("Choose a username").fill(I.username);
  await i.getByLabel("Choose a password").fill(I.password);
  await i.getByLabel("Password again").fill(I.password);
  await i.locator("form").filter({ hasText: "Create account and join" }).getByRole("checkbox").check();
  await i.getByRole("button", { name: "Create account and join" }).click();

  // First visit: the walkthrough with the example Gram
  await expect(i.getByRole("heading", { name: "Here's an example" })).toBeVisible();
  await i.waitForTimeout(3500);
  await i.screenshot({ path: `${shots}/2-walkthrough.png` });
  await i.getByRole("button", { name: "Skip" }).click();

  // ---- Interviewee: fill in the Gram ----
  const board = i.getByRole("group", { name: "Your Gram" });
  const box = (await board.boundingBox())!;
  const at = (u: number, v: number) => ({ x: box.x + (64 + u * (1200 - 82)) * (box.width / 1200), y: box.y + (18 + ((1 - v) / 2) * (680 - 36)) * (box.width / 1200) });
  const notes: [number, number, string][] = [
    [0.05, 0.6, "Got the offer"],
    [0.25, -0.6, "No laptop for a week, so I read policy PDFs for three days and wondered if I'd made the right call"],
    [0.55, 0.5, "Shipped my first project"],
    [0.85, -0.2, "Reorg"],
  ];
  for (const [u, v, text] of notes) {
    // first click closes any open note, second click adds one
    await i.mouse.click(at(u, v).x, at(u, v).y);
    if (!(await i.getByLabel("Sticky text").isVisible().catch(() => false))) await i.mouse.click(at(u, v).x, at(u, v).y);
    await i.getByLabel("Sticky text").fill(text);
    await i.keyboard.press("Escape");
  }
  await expect(i.locator("[data-pin]")).toHaveCount(4);

  // Drag a pin: the moment moves, the note stays
  const pin = at(0.85, -0.2);
  await i.mouse.move(pin.x, pin.y);
  await i.mouse.down();
  await i.mouse.move(pin.x, pin.y + 60, { steps: 6 });
  await i.mouse.up();

  await i.getByRole("button", { name: "Draw my curve" }).click();
  await i.getByLabel("Where your journey starts").fill("When I accepted the offer, Jan 2026");
  await expect(i.getByText("All changes saved")).toBeVisible({ timeout: 10_000 });
  await i.waitForTimeout(1200);
  await i.screenshot({ path: `${shots}/3-gram-editor.png`, fullPage: true });

  // Reload: the Gram was autosaved
  await i.reload();
  await expect(i.locator("[data-pin]")).toHaveCount(4);
  await expect(i.getByLabel("Where your journey starts")).toHaveValue("When I accepted the offer, Jan 2026");

  // The Researcher can't see it until it's done
  await r.goto(r.url() + "/overlay");
  await expect(r.getByText("No completed Grams yet")).toBeVisible();

  await i.getByRole("button", { name: "I'm done" }).click();
  await i.getByRole("button", { name: "Yes, I'm done" }).click();
  await expect(i.getByText("can now see your Gram")).toBeVisible();

  // Export from the Interviewee side
  await i.getByRole("button", { name: "Export" }).click();
  await expect(i.getByAltText("Preview of the exported image")).toBeVisible();
  await i.screenshot({ path: `${shots}/4-export-dialog.png` });
  const dl = i.waitForEvent("download");
  await i.getByRole("button", { name: "Save file" }).click();
  expect((await dl).suggestedFilename()).toMatch(/^emogram-my-gram-\d{4}-\d\d-\d\d\.png$/);
  await i.getByRole("button", { name: "Close" }).click();

  // ---- Researcher: Overlay, the Gram, export ----
  await r.reload();
  await expect(r.getByRole("button", { name: "Alex Tan", exact: true })).toBeVisible();
  await r.screenshot({ path: `${shots}/5-overlay.png`, fullPage: true });
  // Any pin can be opened on its own, highlighted or not.
  await r.getByRole("button", { name: "Alex Tan: Reorg" }).click();
  await expect(r.locator(".ov-panel .said")).toHaveText(/Reorg/);
  await r.screenshot({ path: `${shots}/5b-overlay-sticky.png`, fullPage: true });
  await r.locator(".ov-panel").getByRole("button", { name: "Close" }).click();
  await r.getByRole("button", { name: "Export" }).click();
  await r.getByLabel("Remove names, for sharing with a client").check();
  await r.getByRole("radio", { name: "PDF" }).check();
  const pdf = r.waitForEvent("download");
  await r.getByRole("button", { name: "Save file" }).click();
  expect((await pdf).suggestedFilename()).toMatch(/^emogram-overlay-names-removed-.*\.pdf$/);
  await r.screenshot({ path: `${shots}/6-overlay-export.png` });
  await r.getByRole("button", { name: "Close" }).click();

  await r.goto(r.url().replace(/\/overlay$/, ""));
  await r.getByRole("link", { name: "Done · view" }).click();
  await expect(r.getByRole("heading", { name: "Alex Tan's Gram" })).toBeVisible();
  // The Researcher can lay a curve over the Gram whatever the Interviewee chose.
  const showCurve = r.getByLabel("Show curve");
  const was = await showCurve.isChecked();
  await showCurve.setChecked(!was);
  await expect(showCurve).toBeChecked({ checked: !was });
  if (was) await showCurve.check();

  // The Researcher colours a Sticky. It's saved, but the Interviewee still sees yellow.
  const reorg = r.locator("[data-sticky]", { hasText: "Reorg" });
  await reorg.click();
  await r.getByRole("radio", { name: "Blue" }).click();
  await expect(reorg).toHaveCSS("background-color", "rgb(199, 227, 255)");
  await r.screenshot({ path: `${shots}/7b-researcher-colours.png`, fullPage: true });
  await r.reload();
  await expect(r.locator("[data-sticky]", { hasText: "Reorg" })).toHaveCSS("background-color", "rgb(199, 227, 255)");
  await i.reload();
  await expect(i.locator("[data-sticky]", { hasText: "Reorg" })).toHaveCSS("background-color", "rgb(255, 233, 138)");
  await r.screenshot({ path: `${shots}/7-researcher-gram.png`, fullPage: true });
});

test("Interviewees on a phone-sized screen are asked to use a laptop", async ({ browser }) => {
  const ctx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const p = await ctx.newPage();
  await signIn(p, I.username, I.password);
  await expect(p.getByRole("heading", { name: "Please use a laptop or desktop" })).toBeVisible();
  await expect(p.getByRole("group", { name: "Your Gram" })).toBeHidden();
  await p.screenshot({ path: `${shots}/8-phone-block.png` });
});

test("Someone else's Gram and Project can't be reached", async ({ browser }) => {
  const ctx = await browser.newContext();
  const p = await ctx.newPage();
  await signIn(p, I.username, I.password);
  // An Interviewee can't open the Researcher area
  await p.goto("/r");
  await expect(p).not.toHaveURL(/\/r$/);
  // Autosave refuses a Project they're not in
  const res = await p.request.put("/api/grams/00000000-0000-0000-0000-000000000000", {
    data: { startLabel: "", stickies: [], curveOn: false, pinsOnly: false },
  });
  expect(res.status()).toBe(409);
  // Signed out: no autosave at all
  const anon = await browser.newContext();
  const res2 = await anon.request.put("http://localhost:3200/api/grams/00000000-0000-0000-0000-000000000000", {
    data: { startLabel: "", stickies: [], curveOn: false, pinsOnly: false },
  });
  expect(res2.status()).toBe(401);
});
