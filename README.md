# Emogram

Emotional seismograms, filled in at your own pace. A Researcher runs a **Project** with one
**Primer** and sends an invite link. Each **Interviewee** signs up, fills in their **Gram** (a
chart of how they felt over time, with a **Sticky** and **Pin** for each moment) and presses
"I'm done". The Researcher layers everyone's completed Grams in the **Overlay**, which
highlights shared highs and lows, and exports any of it as PNG, JPG, SVG or PDF, with a
name-free version for clients.

Decisions behind the design are on the Trello map card "MAP: Emogram". The throwaway
prototype that settled the interactions lives on the branch `prototype/emogram-sticky-curve-overlay`
(never merge it).

## Running it locally

You need Node 24 and Postgres.

```sh
npm install
cp .env.example .env.local          # then point DATABASE_URL at your database
createdb emogram_dev && createdb emogram_test
npm run db:migrate
npm run researcher:create -- <username> "<Display name>"   # prints a temporary password
npm run dev
```

Researchers are created with that script and choose their own password the first time they
sign in. Interviewees can only join through a Project's invite link.

## Checks

```sh
npm test            # unit tests: curve, overlap areas, export
npm run test:e2e    # end-to-end: whole loop in a real browser, against emogram_test
npm run typecheck
npm run lint
```

The end-to-end tests reset the `emogram_test` database every run.

## How it's built

- Next.js 16 (App Router) with server actions; Cache Components is off because every page depends on who's signed in.
- Postgres through Drizzle ORM (`src/db/schema.ts`, migrations in `drizzle/`).
- Emogram's own username and password accounts: Argon2 hashes, database sessions in an httpOnly cookie (`src/lib/auth`).
- Gram logic shared by the editor, the Overlay and export lives in `src/lib/gram` (monotone curve, chart geometry, overlap areas) and `src/lib/export` (standalone SVG; PNG, JPG and PDF are drawn from it).

| Who | Page |
| --- | --- |
| Researcher | `/r` Projects · `/r/p/:id` invite link, Interviewees, Primer · `/r/p/:id/overlay` · `/r/p/:id/gram/:gramId` |
| Interviewee | `/invite/:token` join · `/g/:projectId` their Gram (laptop or desktop only) |
| Everyone | `/sign-in` · `/account/password` |

## Running with Docker

The `Dockerfile` builds one image that runs anywhere Docker does. On start it brings the
database up to date, then serves the app on port 3000.

**On one machine, with its own database** (`compose.yaml`):

```bash
docker compose up --build -d                      # then open http://localhost:8080
docker compose exec app node scripts/create-researcher.mjs <username> "<Display name>"
```

The database lives in the `db-data` volume, so it survives restarts and rebuilds.
`docker compose down -v` deletes it. To let others on your network join, set `APP_URL`
to an address they can reach (e.g. `APP_URL=http://192.168.1.20:8080 docker compose up -d`),
because invite links are built from it.

**Backups** (compose only). The `backup` service saves the whole database every night at
02:00 Singapore time to `./backups/emogram-<date>.dump` and keeps the newest 14. Change this
with `BACKUP_AT`, `BACKUP_KEEP` and `BACKUP_PATH`.

```bash
docker compose exec backup backup.sh now          # back up straight away
docker compose logs backup                        # see when backups ran
```

A backup on the same machine won't survive that machine being lost, so copy `./backups`
somewhere else as well, e.g. a nightly `rclone sync ./backups <cloud-remote>:emogram-backups`
from cron, or your host's volume snapshots.

To restore one (this replaces everything in the database):

```bash
docker compose stop app
docker compose exec -T db pg_restore --clean --if-exists --no-owner -U emogram -d emogram < backups/emogram-<date>.dump
docker compose start app
```

**Hosted**: build and push the image, then run it with:

| Variable | |
| --- | --- |
| `DATABASE_URL` | Required. A managed Postgres in Singapore (e.g. `ap-southeast-1`) is better than one in a container: it has backups. |
| `APP_URL` | The public `https://` address, for invite links. |
| `COOKIE_SECURE` | Leave unset when served over https. `false` only for plain http (the compose file sets this). |
| `SKIP_MIGRATIONS` | `1` if you run migrations as their own step, e.g. when running several copies. |

Any container host with a Singapore region works (e.g. Google Cloud Run, AWS App Runner or
ECS, Fly.io, Render, DigitalOcean App Platform, or a plain VM). Put it behind https.

## Deploying without Docker

Host the app and the database in a Singapore region (for example Vercel with Neon or
Supabase in `ap-southeast-1`), set `DATABASE_URL`, run `npm run db:migrate`, and set
`APP_URL` to the public address so invite links are right.

## Not done yet

- No lawyer has checked the consent wording (`src/lib/gram/copy.ts`) or how long Grams are kept.
- No rate limit on sign-in attempts, and no password reset by email (Researchers reset Interviewees' passwords).
- No way to close or delete a Project from the app.
- Exports use a system font and a light palette; PDFs are an image on an A4 page; very long notes are cut off with "…".
