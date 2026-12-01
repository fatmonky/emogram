## Emogram

The server is Clojure on the JVM (`src/emogram/server/*.clj`, `deps.edn`). The browser app is
ClojureScript built by shadow-cljs (`src/emogram/client`, `shadow-cljs.edn`). Code both sides
use is `.cljc` (`src/emogram/gram/doc.cljc`, `sticky_colors.cljc`). Only the Playwright tests
(`e2e/`) are JavaScript.

## Work REPL-first

Treat the running program as the place where code is written; the file is where it's kept.

1. Start the REPLs if they aren't running (`.nrepl-port` and `.shadow-cljs/nrepl.port` exist
   when they are): `npm run serve:dev` for the server (web server plus nREPL in one process),
   and `npm run dev` for the browser app, with the app open in a browser for `--cljs`.
2. Explore before changing: evaluate the functions you'll touch against real data, e.g.
   `scripts/eval -n emogram.server.db '(query "select id, status from grams limit 3" [])'`.
   In the browser: `scripts/eval --cljs -n emogram.gram.curve '(make-curve [])'`.
3. Grow the change at the REPL in small forms, until each one returns what you expect.
4. Save it to the file. The edit hook lints the file and loads server code into the running
   REPL; the browser app reloads itself.
5. Write the test that pins the behaviour down, then run the tests.

A step is done when the REPL returns the expected value for the real case, not when the code
compiles. For anything touching the database, sign-in or the Researcher/Interviewee boundary,
also drive it over HTTP (`curl` against `localhost:$PORT`) or with the e2e tests.

`(user/reset)` reloads changed server namespaces from disk; `(user/run-tests)` runs the server
tests in the REPL.

## How the code is written

- Keep functions pure and data-in, data-out; put database, HTTP and the clock at the edges
  (handlers in `api.clj`, components in `client/`). Gram logic in `src/emogram/gram` stays pure.
- Validate input where it enters: request bodies in the handler (`doc/parse-doc` for autosave).
- Put code the browser app and server both need in `.cljc`, with reader conditionals only for
  the platform-specific line.
- Name side effects with `!` and predicates with `?`; give public functions a one-line docstring
  that says what it returns.
- Keep state reload-safe: `defonce` for atoms and servers; route handlers are referenced by var
  (`#'me`) so redefining one changes the running server.

## Gotchas

- JSON is camelCase on the wire and kebab-case keywords in Clojure (`emogram.server.json` on the
  server, `emogram.json` in the browser app). Maps keyed by Sticky id travel as `[id colour]`
  pairs so ids aren't keywordized.
- A Project past `expires_at` must look gone: every query that reads a Project, its invite or
  its Grams filters on `expires_at > now()`, before `emogram.server.retention` deletes it.
- SQL uses `?` parameters. The JDBC URL sets `stringtype=unspecified`, so a uuid can be passed as
  a string.
- Password hashes are Argon2id PHC strings shared with the first (Node) version of Emogram; the
  e2e setup makes its hash with `@node-rs/argon2` to keep checking that.
- Every Reagent component is a React function component (`create-compiler {:function-components true}`
  in `emogram.client.core`), so components use React hooks directly.
- In the browser app, read anything from a React event (e.g. `.-currentTarget`) before a `p/let`:
  its bindings can run after React has cleared the event.
- Keep `drizzle/`, its `meta/_journal.json` and the `drizzle.__drizzle_migrations` table: existing
  databases rely on them. Add migrations with `npm run db:new-migration -- <name>`.
- shadow-cljs 3 needs Java 21 or later; this machine uses Java 25 (Homebrew `openjdk@25`).

## Checks

The Stop hook runs `npm run lint` and `npm test` whenever Clojure files have changed, and sends
failures back. Before finishing a change, also run `npm run test:e2e` (it builds the jar and the
release browser app first) and get all of it green.
