import { config } from "dotenv";
import { defineConfig, devices } from "@playwright/test";
import { E2E_PORT } from "./e2e/fixtures";

config({ path: ".env.local" });

export default defineConfig({
  testDir: "e2e",
  globalSetup: "./e2e/global-setup.mts",
  fullyParallel: false,
  workers: 1,
  timeout: 240_000,
  use: { baseURL: `http://localhost:${E2E_PORT}`, ...devices["Desktop Chrome"], viewport: { width: 1440, height: 900 } },
  webServer: {
    command: `npx next dev -p ${E2E_PORT}`,
    port: E2E_PORT,
    reuseExistingServer: false,
    env: { DATABASE_URL: process.env.TEST_DATABASE_URL!, NEXT_DIST_DIR: ".next-e2e" },
    timeout: 120_000,
  },
});
