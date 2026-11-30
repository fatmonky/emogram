// Resets the test database and creates a Researcher with a temporary password.
// The hash is made by @node-rs/argon2, as the first version of Emogram made them, so every
// run also checks that the Clojure server still accepts those hashes.
const { execFileSync } = require("child_process");
const { hash } = require("@node-rs/argon2");
const { Client } = require("pg");
const { E2E_RESEARCHER } = require("./fixtures-shared.js");

module.exports = async function globalSetup() {
  const url = process.env.TEST_DATABASE_URL;
  if (!url) throw new Error("TEST_DATABASE_URL is not set");
  execFileSync("java", ["-jar", "target/emogram.jar", "migrate"], { env: { ...process.env, DATABASE_URL: url }, stdio: "inherit" });
  const db = new Client({ connectionString: url });
  await db.connect();
  try {
    await db.query("truncate users, sessions, projects, participants, grams cascade");
    await db.query(
      "insert into users (username, display_name, password_hash, role, must_change_password) values ($1, $2, $3, 'researcher', true)",
      [E2E_RESEARCHER.username, E2E_RESEARCHER.name, await hash(E2E_RESEARCHER.temporary)],
    );
  } finally {
    await db.end();
  }
};
