import { expect, test, type Browser } from "@playwright/test";

// Under the Overlay, Journeys groups people whose curves rise and fall alike and lists each
// person's shape measures. It follows the Overlay's people switches and Hide names.

const shots = "test-results/screens";

async function finishGram(browser: Browser, invite: string, name: string, pts: number[][]) {
  const req = (await browser.newContext()).request;
  const join = await req.post(`/api/invite/${invite.split("/invite/")[1]}/new`, {
    data: { displayName: name, username: `jy-${name.toLowerCase()}`, password: "jy-pass-12", confirm: "jy-pass-12", consent: true },
  });
  expect(join.ok()).toBe(true);
  const projectId = (await join.json()).redirect.split("/g/")[1];
  const stickies = pts.map(([u, v], k) => ({ id: `s${k}`, u, v, text: `${name} ${k}`, w: 150, h: 88, ox: 12, oy: -100, hidden: false, z: 1 }));
  expect((await req.put(`/api/grams/${projectId}`, { data: { startLabel: "Start", stickies, curveOn: true, pinsOnly: false } })).ok()).toBe(true);
  expect((await req.post(`/api/my/projects/${projectId}/done`, { data: {} })).ok()).toBe(true);
}

test("Journeys groups alike curves and lists each person's shape", async ({ browser }) => {
  const r = await (await browser.newContext()).newPage();
  await r.goto("/sign-up");
  await r.getByLabel("Your name").fill("Journeys Researcher");
  await r.getByLabel("Choose a username").fill("jy-r1");
  await r.getByLabel("Choose a password").fill("jy-pass-12");
  await r.getByLabel("Password again").fill("jy-pass-12");
  await r.getByRole("button", { name: "Create account" }).click();
  await r.getByLabel("Project name").fill("Journeys Project");
  await r.getByRole("checkbox").check();
  await r.getByRole("button", { name: "Create Project" }).click();
  const invite = await r.getByLabel("Invite link").inputValue();

  const people: [string, number[][]][] = [
    ["Aisha", [[0, 0.3], [0.2, -0.6], [0.5, 0.1], [1, 0.6]]],
    ["Ben", [[0, 0.2], [0.3, -0.8], [0.7, 0.2], [1, 0.5]]],
    ["Chen", [[0, 0.4], [0.25, -0.5], [1, 0.7]]],
    ["Devi", [[0, 0.6], [0.4, 0.3], [0.7, -0.2], [1, -0.7]]],
    ["Marcus", [[0, 0.7], [0.5, 0.2], [1, -0.8]]],
    ["Siti", [[0, 0.5], [0.6, 0], [1, -0.6]]],
    ["Tom", [[0, 0], [0.2, 0.6], [0.4, -0.5], [0.6, 0.6], [0.8, -0.4], [1, 0.3]]],
    ["Uma", [[0, -0.1], [0.25, 0.7], [0.5, -0.6], [0.75, 0.5], [1, -0.2]]],
  ];
  for (const [name, pts] of people) await finishGram(browser, invite, name, pts);

  await r.goto(r.url() + "/overlay");
  const section = r.locator("section", { has: r.getByRole("heading", { name: "Journeys" }) });
  const groups = section.locator(".journey-group");
  await expect(groups).toHaveCount(3);
  await expect(groups.nth(0)).toContainText("Group 1: Dipped early, then recovered");
  await expect(groups.nth(0)).toContainText("3 people: Aisha, Ben, Chen");
  await expect(groups.nth(1)).toContainText("Fell, ending at their lowest");
  await expect(groups.nth(1)).toContainText("Devi, Marcus, Siti");
  await expect(groups.nth(2)).toContainText("Up and down");
  await expect(groups.nth(2)).toContainText("2 people: Tom, Uma");
  await section.scrollIntoViewIfNeeded();
  await r.screenshot({ path: `${shots}/14-journeys.png`, fullPage: true });

  // Each person's shape, sortable
  const table = section.getByRole("table");
  await expect(table.locator("tbody tr")).toHaveCount(8);
  await expect(table.getByRole("row", { name: /^Ben/ })).toContainText("-0.80, early (30%)");
  await table.getByRole("button", { name: "Lowest point" }).click();
  await expect(table.locator("tbody tr").first()).toContainText(/Ben|Marcus/);
  await table.getByRole("button", { name: "Recovered" }).click();
  await expect(table.locator("tbody tr").first()).toContainText(/Devi|Marcus|Siti/);

  // The Researcher can choose the number of groups
  await section.getByLabel("Groups").selectOption("2");
  await expect(groups).toHaveCount(2);
  await section.getByLabel("Groups").selectOption("auto");
  await expect(groups).toHaveCount(3);

  // Journeys can be exported, with the groups on screen and names removed if asked
  await r.getByRole("button", { name: "Export" }).click();
  await r.getByLabel("What to export").selectOption("journeys");
  await r.getByRole("radio", { name: "SVG" }).check();
  const save = async () => {
    const dl = r.waitForEvent("download");
    await r.getByRole("button", { name: "Save file" }).click();
    const fs = await import("node:fs/promises");
    return { name: (await dl).suggestedFilename(), svg: await fs.readFile((await (await dl).path())!, "utf8") };
  };
  const named = await save();
  expect(named.name).toMatch(/^emogram-journeys-\d{4}-\d{2}-\d{2}\.svg$/);
  for (const text of ["Journeys: 8 people", "Best fit: 3 groups", "Group 1: Dipped early, then recovered",
    "3 people: Aisha, Ben, Chen", "Group 3: Up and down", "-0.80, early (30%)"]) {
    expect(named.svg).toContain(text);
  }
  await r.getByLabel("Remove names, for sharing with a client").check();
  const anon = await save();
  expect(anon.name).toContain("names-removed");
  expect(anon.svg).not.toContain("Aisha");
  expect(anon.svg).toContain("Names removed");
  await r.getByRole("dialog").getByRole("button", { name: "Close" }).click();

  // Click a group to see only its people in the Overlay, then step through the groups
  const switchedOn = r.locator("button.person[aria-pressed=true]");
  const bar = r.getByRole("region", { name: "Group shown" });
  await groups.nth(0).click();
  await expect(bar).toContainText("Showing only Group 1: Dipped early, then recovered · 3 people");
  await expect(switchedOn).toHaveText(["Aisha", "Ben", "Chen"]);
  await expect(bar.getByRole("button", { name: /← Group/ })).toHaveCount(0);
  await bar.getByRole("button", { name: "Group 2 →" }).click();
  await expect(switchedOn).toHaveText(["Devi", "Marcus", "Siti"]);
  await expect(groups).toHaveCount(3);
  await expect(groups.nth(1)).toHaveAttribute("aria-pressed", "true");
  await expect(groups.nth(1)).toContainText("Shown in the Overlay above");
  // The card is a button, so the keyboard works too
  await groups.nth(2).focus();
  await r.keyboard.press("Enter");
  await expect(switchedOn).toHaveText(["Tom", "Uma"]);
  await expect(bar.getByRole("button", { name: /Group 4/ })).toHaveCount(0);
  await bar.getByRole("button", { name: "Show everyone" }).click();
  await expect(switchedOn).toHaveCount(8);
  await expect(bar).toHaveCount(0);

  // Follows the people switches and Hide names
  await r.getByRole("button", { name: "Tom", exact: true }).click();
  await expect(table.locator("tbody tr")).toHaveCount(7);
  await r.getByLabel("Hide names").check();
  await expect(section).not.toContainText("Aisha");
  await expect(groups.nth(0)).toContainText("Interviewee 1");
});
