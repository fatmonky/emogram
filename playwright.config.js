// End-to-end tests: the whole loop in a real browser, against the built app and emogram_test.
// `npm run test:e2e` builds first.
require("dotenv").config({ path: ".env.local", quiet: true });
const { defineConfig, devices } = require("@playwright/test");
const { E2E_PORT } = require("./e2e/fixtures-shared.js");

module.exports = defineConfig({
  testDir: "e2e",
  globalSetup: "./e2e/global-setup.js",
  fullyParallel: false,
  workers: 1,
  timeout: 240_000,
  use: { baseURL: `http://localhost:${E2E_PORT}`, ...devices["Desktop Chrome"], viewport: { width: 1440, height: 900 } },
  webServer: {
    command: "java -jar target/emogram.jar",
    port: E2E_PORT,
    reuseExistingServer: false,
    env: { DATABASE_URL: process.env.TEST_DATABASE_URL, PORT: String(E2E_PORT) },
    timeout: 60_000,
  },
});
