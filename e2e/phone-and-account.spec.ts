import { devices, expect, test, type Browser, type Page } from "@playwright/test";

// Interviewees can fill in their Gram on a phone; Researchers can delete their own account.

const shots = "test-results/screens";

async function newResearcherWithProject(browser: Browser, username: string, project: string) {
  const r = await (await browser.newContext()).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Phone Researcher");
  await r.getByLabel("Choose a username").fill(username);
  await r.getByLabel("Choose a password").fill("phone-pass-1");
  await r.getByLabel("Password again").fill("phone-pass-1");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill(project);
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  return { r, invite: await r.getByLabel("Invite link").inputValue() };
}

async function joinOnPhone(browser: Browser, invite: string, username: string) {
  const ctx = await browser.newContext({ ...devices["iPhone 13"] });
  const i = await ctx.newPage();
  await i.goto(invite);
  await i.getByLabel("Your name").fill("Phone Interviewee");
  await i.getByLabel("Choose a username").fill(username);
  await i.getByLabel("Choose a password").fill("phone-pass-1");
  await i.getByLabel("Password again").fill("phone-pass-1");
  await i.locator("form").filter({ hasText: "Create account and join" }).getByRole("checkbox").check();
  await i.getByRole("button", { name: "Create account and join" }).click();
  await i.getByRole("button", { name: "Skip" }).click();
  return i;
}

async function signInFails(page: Page, username: string) {
  await page.goto("/sign-in");
  await page.getByLabel("Username").fill(username);
  await page.getByLabel("Password").fill("phone-pass-1");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("alert")).toContainText("don't match");
}

test("An Interviewee fills in their Gram on a phone", async ({ browser }) => {
  const { invite } = await newResearcherWithProject(browser, "phone-r1", "Phone Gram");
  const i = await joinOnPhone(browser, invite, "phone-i1");

  // Held upright, the chart keeps a readable size and scrolls sideways; the page itself doesn't
  const board = i.getByRole("group", { name: "Your Gram" });
  await expect(i.getByText("On a phone, turn it sideways to see your whole Gram.")).toBeVisible();
  expect((await board.boundingBox())!.width).toBeGreaterThanOrEqual(720);
  expect(await i.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)).toBe(0);

  // A tap adds a Sticky, which saves
  await board.scrollIntoViewIfNeeded();
  const bb = (await board.boundingBox())!;
  await i.touchscreen.tap(bb.x + 160, bb.y + bb.height * 0.3);
  await i.keyboard.type("Lovely first week");
  await expect(i.getByRole("status").filter({ hasText: "All changes saved" })).toBeVisible();
  await i.screenshot({ path: `${shots}/8-phone-gram.png` });
  await i.reload();
  const note = i.locator("[data-sticky]", { hasText: "Lovely first week" });
  await expect(note).toBeVisible();

  // A finger that lands beside the pin, not on it, still drags it, and adds no Sticky
  const pin = i.locator("[data-pin]");
  await pin.scrollIntoViewIfNeeded();
  const before = (await pin.boundingBox())!;
  const cx = before.x + before.width / 2, cy = before.y + before.height / 2;
  const cdp = await i.context().newCDPSession(i);
  const touch = (type: string, x: number, y: number) =>
    cdp.send("Input.dispatchTouchEvent", { type, touchPoints: type === "touchEnd" ? [] : [{ x, y }] });
  await touch("touchStart", cx + 24, cy + 10);
  for (let k = 1; k <= 10; k++) await touch("touchMove", cx + 24 + k * 8, cy + 10 + k * 6);
  await touch("touchEnd", 0, 0);
  const after = (await pin.boundingBox())!;
  expect(after.x - before.x).toBeGreaterThan(60);
  expect(after.y - before.y).toBeGreaterThan(40);
  await expect(i.locator("[data-sticky]")).toHaveCount(1);
  await expect(i.getByRole("status").filter({ hasText: "All changes saved" })).toBeVisible();

  // The Primer folds away, so it doesn't cover the chart
  const primer = i.locator(".primer");
  await i.evaluate(() => window.scrollTo(0, 0));
  await i.screenshot({ path: `${shots}/9-phone-primer-open.png` });
  await primer.getByRole("button", { name: "Hide Primer" }).click();
  await i.screenshot({ path: `${shots}/9b-phone-primer-closed.png` });
  await expect(primer.getByText("Think about")).toHaveCount(0);
  await primer.getByRole("button", { name: "Show Primer" }).click();
  await expect(primer.locator("p")).toBeVisible();

  // A hidden note still goes into the export, and one button brings hidden notes back
  await note.click();
  // Hide is big enough for a fingertip, and clear of the note's pin
  const hide = await i.getByRole("button", { name: "Hide", exact: true }).boundingBox();
  const pinBox = await i.locator(`[data-pin="${await note.getAttribute("data-sticky")}"]`).boundingBox();
  expect(hide!.height).toBeGreaterThanOrEqual(44);
  const apart = hide!.x + hide!.width < pinBox!.x || pinBox!.x + pinBox!.width < hide!.x || hide!.y + hide!.height < pinBox!.y || pinBox!.y + pinBox!.height < hide!.y;
  expect(apart).toBe(true);
  await expect(i.getByRole("button", { name: "Fit text" })).toHaveCount(0);
  await i.getByRole("button", { name: "Hide", exact: true }).last().click();
  await expect(note).toBeHidden();
  await i.getByRole("button", { name: "Export" }).click();
  await i.getByRole("radio", { name: "SVG" }).check();
  const dl = i.waitForEvent("download");
  await i.getByRole("button", { name: "Save file" }).click();
  const fs = await import("node:fs/promises");
  expect(await fs.readFile((await (await dl).path())!, "utf8")).toContain("Lovely");
  await i.getByRole("button", { name: "Close" }).click();
  await i.getByRole("button", { name: "Show hidden notes (1)" }).click();
  await expect(note).toBeVisible();
  await expect(i.getByRole("button", { name: /Show hidden notes/ })).toHaveCount(0);
});

test("A Researcher deletes their account, with their Projects and Interviewees", async ({ browser }) => {
  const { r, invite } = await newResearcherWithProject(browser, "phone-r2", "Doomed Project");
  const i = await joinOnPhone(browser, invite, "phone-i2");
  await expect(i.getByRole("group", { name: "Your Gram" })).toBeVisible();

  await r.getByRole("banner").getByRole("link", { name: "Account" }).click();
  await r.getByText("Delete my account and all my Projects").click();
  await r.getByLabel("Your password, to confirm").fill("not-my-password");
  await r.getByRole("button", { name: "Delete my account" }).click();
  await expect(r.getByRole("alert")).toHaveText("That password isn't right.");

  await r.getByLabel("Your password, to confirm").fill("phone-pass-1");
  await r.getByRole("button", { name: "Delete my account" }).click();
  await expect(r.getByRole("status")).toHaveText("Your account has been deleted.");
  await expect(r.getByRole("button", { name: "Sign out" })).toHaveCount(0);

  // Both accounts are gone, and so is the invite
  await signInFails(r, "phone-r2");
  await signInFails(r, "phone-i2");
  await r.goto(invite);
  await expect(r.getByRole("heading", { name: "This invite link doesn't work" })).toBeVisible();
});

test("An Interviewee deletes their account and their Gram", async ({ browser }) => {
  const { r, invite } = await newResearcherWithProject(browser, "phone-r3", "Kept Project");
  const i = await joinOnPhone(browser, invite, "phone-i3");
  await expect(i.getByRole("group", { name: "Your Gram" })).toBeVisible();
  await r.reload();
  await expect(r.getByText("Phone Interviewee")).toBeVisible();

  await i.goto("/account/password");
  await i.getByText("Delete my account and my Grams").click();
  await i.getByLabel("Your password, to confirm").fill("phone-pass-1");
  await i.getByRole("button", { name: "Delete my account" }).click();
  await expect(i.getByRole("status")).toHaveText("Your account has been deleted.");

  // Gone from the Researcher's Project, which carries on
  await signInFails(i, "phone-i3");
  await r.reload();
  await expect(r.getByRole("heading", { name: "Kept Project" })).toBeVisible();
  await expect(r.getByText("Phone Interviewee")).toHaveCount(0);
});
