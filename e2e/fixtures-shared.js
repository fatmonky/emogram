// Test-only accounts used by the end-to-end tests against the emogram_test database.
module.exports = {
  E2E_RESEARCHER: { username: "e2e.researcher", name: "Test Researcher", temporary: "e2e-temporary-pass", password: "e2e-researcher-pass" },
  E2E_INTERVIEWEE: { username: "e2e.interviewee", name: "Alex Tan", password: "e2e-interviewee-pass" },
  E2E_PORT: 3200,
};
