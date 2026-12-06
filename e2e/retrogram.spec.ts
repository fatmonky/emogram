import { execFileSync } from "node:child_process";
import { expect, test, type Browser, type Page } from "@playwright/test";
import { Client } from "pg";

// Any account can look back on a year in a Retrogram that only they see. An account with no
// Project is an Individual's; it becomes a Researcher's once it runs a Project.

const shots = "test-results/screens";
const year = new Date().getFullYear();

async function sql(text: string, params: unknown[] = []) {
  const db = new Client({ connectionString: process.env.TEST_DATABASE_URL });
  await db.connect();
  try {
    return (await db.query(text, params)).rows;
  } finally {
    await db.end();
  }
}

const sweep = () =>
  execFileSync("java", ["-jar", "target/emogram.jar", "delete-expired"], {
    env: { ...process.env, DATABASE_URL: process.env.TEST_DATABASE_URL },
  }).toString();

async function signUp(browser: Browser, username: string, name: string) {
  const page = await (await browser.newContext({ acceptDownloads: true })).newPage();
  await page.goto("/sign-up");
  await page.getByLabel("Your name").fill(name);
  await page.getByLabel("Choose a username").fill(username);
  await page.getByLabel("Choose a password").fill("retro-pass-1");
  await page.getByLabel("Password again").fill("retro-pass-1");
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page.getByRole("heading", { name: "Your Retrograms" })).toBeVisible();
  return page;
}

async function startRetrogram(page: Page, y: number) {
  // After the first, starting another waits behind a link
  const another = page.getByText("Start a Retrogram for another year");
  if ((await another.isVisible()) && !(await page.getByLabel("Year").isVisible())) await another.click();
  await page.getByLabel("Year").selectOption(String(y));
  await page.getByRole("button", { name: `Start my ${y} Retrogram` }).click();
  await expect(page.getByRole("heading", { name: `Your ${y} Retrogram` })).toBeVisible();
}

test("An Individual charts their year in a Retrogram, then starts a Project", async ({ browser }) => {
  const p = await signUp(browser, "retro-1", "Rita Retro");
  await expect(p.getByRole("heading", { level: 1 })).toHaveText("Your Retrograms");
  await expect(p.getByRole("banner")).toContainText("(Individual)");

  await startRetrogram(p, year);
  await expect(p).toHaveURL(new RegExp(`/y/${year}$`));
  // Jan to Dec, a name for each month
  await expect(p.locator(".board-svg .month")).toHaveText(["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]);
  await expect(p.locator(".primer .expiry")).toContainText("Your Retrogram is deleted in 30 days");

  // Add a Sticky in mid-year; it saves and is there after a reload
  const board = p.getByRole("group", { name: `Your ${year} Retrogram` });
  const bb = (await board.boundingBox())!;
  await p.mouse.click(bb.x + bb.width * 0.5, bb.y + bb.height * 0.25);
  await p.keyboard.type("Moved to Lisbon");
  await p.keyboard.press("Escape");
  await p.mouse.click(bb.x + bb.width * 0.8, bb.y + bb.height * 0.75);
  await p.mouse.click(bb.x + bb.width * 0.8, bb.y + bb.height * 0.75);
  await p.keyboard.type("Rough winter");
  await p.keyboard.press("Escape");
  await p.getByRole("button", { name: "Draw my curve" }).click();
  await expect(p.getByRole("status").filter({ hasText: "All changes saved" })).toBeVisible();
  await p.screenshot({ path: `${shots}/11-retrogram.png`, fullPage: true });
  await p.reload();
  await expect(p.locator("[data-sticky]", { hasText: "Moved to Lisbon" })).toBeVisible();
  await expect(p.locator("[data-pin]")).toHaveCount(2);

  // The export has the months too
  await p.getByRole("button", { name: "Export" }).click();
  await p.getByRole("radio", { name: "SVG" }).check();
  const dl = p.waitForEvent("download");
  await p.getByRole("button", { name: "Save file" }).click();
  const download = await dl;
  expect(download.suggestedFilename()).toMatch(new RegExp(`^emogram-retrogram-${year}-.*\\.svg$`));
  const fs = await import("node:fs/promises");
  const svg = await fs.readFile((await download.path())!, "utf8");
  for (const text of [`My ${year} Retrogram`, "Lisbon", ">Jun<", "31 Dec", `1 Jan ${year}`]) expect(svg).toContain(text);
  await p.getByRole("button", { name: "Close" }).click();

  // Home lists it, and offers only the other years
  await p.getByRole("banner").getByRole("link", { name: "Home" }).click();
  await expect(p.getByRole("listitem").filter({ hasText: `${year} Retrogram` })).toContainText("2 Stickies");
  await expect(p.getByRole("button", { name: /^Start my/ })).toBeHidden();
  await p.getByText("Start a Retrogram for another year").click();
  await expect(p.getByLabel("Year").locator("option")).toHaveCount(4);

  // Start last year's too, then delete it from the list, after a second thought
  await startRetrogram(p, year - 1);
  await p.getByRole("banner").getByRole("link", { name: "Home" }).click();
  const lastYear = p.getByRole("listitem").filter({ hasText: `${year - 1} Retrogram` });
  await lastYear.getByRole("button", { name: `Delete my ${year - 1} Retrogram` }).click();
  await lastYear.getByRole("button", { name: "Cancel" }).click();
  await expect(p.getByRole("link", { name: `${year - 1} Retrogram` })).toBeVisible();
  await lastYear.getByRole("button", { name: `Delete my ${year - 1} Retrogram` }).click();
  await expect(lastYear).toContainText("This can't be undone.");
  await p.screenshot({ path: `${shots}/11b-retrogram-delete-from-list.png`, fullPage: true });
  await lastYear.getByRole("button", { name: `Delete my ${year - 1} Retrogram` }).click();
  await expect(p.getByRole("status").filter({ hasText: `Your ${year - 1} Retrogram was deleted.` })).toBeVisible();
  await expect(p.getByRole("link", { name: `${year - 1} Retrogram` })).toHaveCount(0);
  await expect(p.getByRole("link", { name: `${year} Retrogram` })).toBeVisible();

  // Nobody else can open it
  const other = await signUp(browser, "retro-2", "Other Person");
  await other.goto(`/y/${year}`);
  await expect(other.getByRole("heading", { name: "Not found" })).toBeVisible();

  // A Project makes it a Researcher's account; the Retrograms stay, below the Projects
  await p.getByLabel("Project name").fill("Retro Project");
  await p.getByRole("checkbox").check();
  await p.getByRole("button", { name: "Create Project" }).click();
  await expect(p.getByRole("banner")).toContainText("(Researcher)");
  await p.getByRole("banner").getByRole("link", { name: "Home" }).click();
  await expect(p.getByRole("heading", { level: 1 })).toHaveText("Your Projects");
  await expect(p.getByRole("link", { name: `${year} Retrogram` })).toBeVisible();

  // Deleting it
  await p.getByRole("link", { name: `${year} Retrogram` }).click();
  await p.locator("summary", { hasText: "Delete my Retrogram" }).click();
  await p.getByRole("button", { name: "Delete my Retrogram" }).click();
  await expect(p.getByRole("status").filter({ hasText: `Your ${year} Retrogram was deleted.` })).toBeVisible();
  await expect(p.getByRole("link", { name: `${year} Retrogram` })).toHaveCount(0);
});

test("An Interviewee can keep a Retrogram, which keeps their account after their Project is deleted", async ({ browser }) => {
  const r = await signUp(browser, "retro-r", "Retro Researcher");
  await r.getByLabel("Project name").fill("Short Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  const i = await (await browser.newContext()).newPage();
  await i.goto(invite);
  await i.getByLabel("Your name").fill("Retro Interviewee");
  await i.getByLabel("Choose a username").fill("retro-i");
  await i.getByLabel("Choose a password").fill("retro-pass-1");
  await i.getByLabel("Password again").fill("retro-pass-1");
  await i.locator("form").filter({ hasText: "Create account and join" }).getByRole("checkbox").check();
  await i.getByRole("button", { name: "Create account and join" }).click();
  await i.getByRole("button", { name: "Skip" }).click();

  // Home, from the top bar, lists the Project and the Retrograms
  await i.getByRole("banner").getByRole("link", { name: "Home" }).click();
  await expect(i.getByRole("link", { name: "Short Project" })).toBeVisible();
  await startRetrogram(i, year - 1);
  await expect(i.locator(".board-svg .today")).toHaveCount(0);

  // The Project runs out: the Interviewee keeps their account, for the Retrogram
  await sql("update projects set expires_at = now() - interval '1 minute' where name = 'Short Project'");
  expect(sweep()).toContain("Deleted 1 expired Project(s), 0 Retrogram(s) and 0 Interviewee account(s).");
  expect(await sql("select 1 from users where username = 'retro-i'")).toHaveLength(1);

  // Then the Retrogram runs out too, and the account goes with it
  await sql("update retrograms set expires_at = now() - interval '1 minute' where user_id = (select id from users where username = 'retro-i')");
  await i.reload();
  await expect(i.getByRole("heading", { name: "Not found" })).toBeVisible();
  expect(sweep()).toContain("Deleted 0 expired Project(s), 1 Retrogram(s) and 1 Interviewee account(s).");
  expect(await sql("select 1 from users where username = 'retro-i'")).toHaveLength(0);
});
