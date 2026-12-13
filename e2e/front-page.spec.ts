import { expect, test } from "@playwright/test";

// The front page, and anyone creating their own Researcher account from it.
test("A visitor reads the front page and creates an account", async ({ page }) => {
  await page.goto("/");
  await expect(page.getByRole("heading", { name: "How a Project runs" })).toBeVisible();
  await expect(page.getByRole("link", { name: /fatmonky\/emogram on GitHub/ })).toHaveAttribute(
    "href",
    "https://github.com/fatmonky/emogram",
  );
  // Every screenshot loads, by an address with its content hash so it can be cached for good
  for (const img of await page.locator("img.shot").all()) {
    await expect(img).toHaveAttribute("src", /^\/images\/[\w-]+\.png\?v=[0-9a-f]{12}$/);
    await img.scrollIntoViewIfNeeded();
    await expect.poll(() => img.evaluate((el: HTMLImageElement) => el.naturalWidth)).toBeGreaterThan(0);
  }

  await page.getByRole("link", { name: "Create an account" }).first().click();
  await expect(page).toHaveURL(/\/sign-up$/);
  const fill = async (username: string, password: string, confirm = password) => {
    await page.getByLabel("Your name").fill("Front Page Researcher");
    await page.getByLabel("Choose a username").fill(username);
    await page.getByLabel("Choose a password").fill(password);
    await page.getByLabel("Password again").fill(confirm);
    await page.getByRole("button", { name: "Create account" }).click();
  };

  await fill("front-page-r", "front-page-pass-1", "front-page-pass-2");
  await expect(page.getByRole("alert")).toHaveText("The two passwords don't match.");

  await fill("front-page-r", "front-page-pass-1");
  // With no Project yet, it's an Individual's account: Retrograms first, Projects below
  await expect(page.getByRole("heading", { level: 1 })).toHaveText("Your Retrograms");
  await expect(page.getByRole("heading", { name: "Your Projects" })).toBeVisible();
  await expect(page.getByRole("banner")).toContainText("(Individual)");
  await expect(page).toHaveURL(/\/r$/);
  // The top bar leads back home from anywhere
  await page.goto("/account/password");
  await page.getByRole("banner").getByRole("link", { name: "Home" }).click();
  await expect(page.getByRole("heading", { name: "Your Retrograms" })).toBeVisible();

  // Signed in, the front page offers the way back instead of sign-up
  await page.goto("/");
  await expect(page.getByRole("link", { name: "Go to your Retrograms" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Create an account" })).toHaveCount(0);

  // Beside it, a button that starts this year's Retrogram (last year's in Jan and Feb), or opens it once started
  const now = new Date();
  const year = now.getMonth() < 2 ? now.getFullYear() - 1 : now.getFullYear();
  for (let i = 0; i < 2; i++) {
    await page.goto("/");
    await page.getByRole("button", { name: `Do your Retrogram for ${year}!` }).click();
    await expect(page.getByRole("heading", { name: `Your ${year} Retrogram` })).toBeVisible();
  }
  await page.goto("/r");
  await expect(page.getByRole("link", { name: `${year} Retrogram` })).toHaveCount(1);

  // The username is now taken
  await page.getByRole("button", { name: "Sign out" }).click();
  await page.waitForURL(/\/sign-in$/);
  await page.goto("/sign-up");
  await fill("front-page-r", "front-page-pass-1");
  await expect(page.getByRole("alert")).toContainText('The username "front-page-r" is taken.');
});

test("A visitor starts their retrospective from the front page, through sign-up or sign-in", async ({ page }) => {
  const now = new Date();
  const year = now.getMonth() < 2 ? now.getFullYear() - 1 : now.getFullYear();
  const startFromFrontPage = async (choice: "Create an account" | "Sign in") => {
    await page.goto("/");
    const button = page.getByRole("button", { name: `Do your ${year} retrospective!` });
    await expect(button).toHaveAttribute("aria-expanded", "false");
    await button.click();
    // It asks them to sign in or make an account first
    const ask = page.getByRole("region", { name: "Start your Retrogram" });
    await expect(ask).toContainText(`Your ${year} Retrogram is yours alone`);
    await ask.getByRole("link", { name: choice }).click();
    await expect(page.getByRole("status")).toHaveText(`Then your ${year} Retrogram opens straight away.`);
  };

  await startFromFrontPage("Create an account");
  await expect(page).toHaveURL(/\/sign-up\?then=retrogram$/);
  await page.screenshot({ path: "test-results/screens/front-page-retro-sign-up.png" });
  await page.getByLabel("Your name").fill("Retro Visitor");
  await page.getByLabel("Choose a username").fill("front-page-retro");
  await page.getByLabel("Choose a password").fill("front-retro-pass-1");
  await page.getByLabel("Password again").fill("front-retro-pass-1");
  await page.getByRole("button", { name: "Create account" }).click();
  await expect(page.getByRole("heading", { name: `Your ${year} Retrogram` })).toBeVisible();
  await expect(page).toHaveURL(new RegExp(`/y/${year}$`));

  await page.getByRole("button", { name: "Sign out" }).click();
  await page.waitForURL(/\/sign-in$/);
  await startFromFrontPage("Sign in");
  await expect(page).toHaveURL(/\/sign-in\?then=retrogram$/);
  await page.getByLabel("Username").fill("front-page-retro");
  await page.getByLabel("Password").fill("front-retro-pass-1");
  await page.getByRole("button", { name: "Sign in" }).click();
  // The same Retrogram opens, not a second one
  await expect(page.getByRole("heading", { name: `Your ${year} Retrogram` })).toBeVisible();
  await page.goto("/r");
  await expect(page.getByRole("link", { name: `${year} Retrogram` })).toHaveCount(1);

  // An ordinary sign-in still goes home
  await page.getByRole("button", { name: "Sign out" }).click();
  await page.waitForURL(/\/sign-in$/);
  await page.getByLabel("Username").fill("front-page-retro");
  await page.getByLabel("Password").fill("front-retro-pass-1");
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByRole("heading", { name: "Your Retrograms" })).toBeVisible();
});
