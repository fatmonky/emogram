# Emogram

Emotional seismograms, filled in at your own pace. A Researcher runs a **Project** with one
**Primer** and sends an invite link. Each **Interviewee** signs up, fills in their **Gram** (a
chart of how they felt over time, with a **Sticky** and **Pin** for each moment) and presses
"I'm done". The Researcher layers everyone's completed Grams in the **Overlay**, which
highlights shared highs and lows, and exports any of it as PNG, JPG, SVG or PDF, with a
name-free version for clients. Under the Overlay, **Journeys** groups people whose curves
rise and fall alike and lists each person's shape (lowest and highest points, how far they
recovered, how many dips), worked out from the curves alone, and exports too. Click a
group to see only its people in the Overlay, and step from one group to the next. The Researcher can send a finished Gram back to be changed,
and remove someone who joined in error. Each Project deletes itself 30 days after it was
created or last reset, and everyone sees the countdown; the Researcher can delete it sooner, from the
Project or straight from the list of Projects.

Anyone with an account can also make a **Retrogram**: their own Gram for a calendar year, from
1 January to 31 December with a line for each month, that nobody else sees. An account that
runs no Project is shown as an **Individual**'s; it becomes a Researcher's once it creates a
Project. Retrograms are deleted 30 days after they're made or last reset, like Projects.
Visitors who aren't signed in see "Do your <year> retrospective!" on the front page: it asks them
to sign in or create an account, then opens their Retrogram straight away.

Decisions behind the design are on the Trello map card "MAP: Emogram". The throwaway
prototype that settled the interactions lives on the branch `prototype/emogram-sticky-curve-overlay`
(never merge it).

## Screenshots

**The Overlay.** Every completed Gram is drawn the same width, from that person's own start to
now. Yellow cells mark where at least the chosen number of people are close together. Click one
to see whose Stickies fall there.

![The Overlay for the example Project: seven Grams, with yellow cells where at least four people are close, and the Stickies behind one highlight listed by person](public/images/overlay-highlight.png)

| A shared high point | A shared low point |
| --- | --- |
| ![The Overlay with a high point selected: both Interviewees' Stickies there are listed](public/images/overlay-high-point.png) | ![The Overlay with a low point selected: both Interviewees' Stickies there are listed](public/images/overlay-low-point.png) |

**A Project**, as the Researcher sees it: the invite link, each Interviewee and their Gram, and
the Primer.

![A Project page with its invite link, two Interviewees whose Grams are done, and the Primer](public/images/project.png)

**One Interviewee's Gram**, opened by the Researcher. Every note shows here, including any the
Interviewee hid.

![A Researcher viewing one Interviewee's Gram, with five Stickies placed above and below the line](public/images/researcher-gram-view.png)

### Exports

The Export dialog previews the file. "Remove names" swaps each name for "Interviewee 1",
"Interviewee 2" and so on, for sharing with a client. From the Overlay you can also export Journeys:
the groups as you have them, then each person's shape as a table (in a PDF, the table carries
onto further pages).

![The Export dialog with a preview of the Overlay, the format buttons and "Remove names" ticked](public/images/export-dialog.png)

| Overlay, names removed | One Gram |
| --- | --- |
| ![An exported Overlay of seven Grams with names removed](public/images/export-overlay-names-removed.png) | ![An exported Gram with its Primer and two Stickies](public/images/export-my-gram.png) |

For the Overlay, "Number each highlight and list its Stickies" (on by default) outlines and
numbers each highlighted area, then lists who is in it and the full text of their Stickies
there: below the chart in a PNG, JPG or SVG, and on the pages after the chart in a PDF.

The same Overlay exported as [PNG](public/images/export-overlay.png) and [SVG](public/images/export-overlay.svg).

## Running it locally

You need Node 24, Java 21 or later (Java 25 is what we use), the [Clojure CLI](https://clojure.org/guides/install_clojure),
[Babashka](https://babashka.org) (`bb`, for `scripts/eval` and the Claude Code hooks) and Postgres.

```sh
npm install                         # a warning that install scripts were skipped is fine
cp .env.example .env.local          # then point DATABASE_URL at your database
createdb emogram_dev && createdb emogram_test
npm run build                       # browser app, and the server as target/emogram.jar
npm run db:migrate
npm start                           # http://localhost:3000
```

Open http://localhost:3000 and choose **Create an account**. Interviewees can only
join through a Project's invite link.

Anyone who can reach the app can create a Researcher account; each one sees only their own
Projects. To close sign-up, set `RESEARCHER_SIGNUP=off` and create Researchers from the
command line instead. They get a temporary password and choose their own when they first sign in:

```sh
npm run researcher:create -- <username> "<Display name>"
```

**While developing**, run `npm run dev` (shadow-cljs rebuilds the browser app as you save and
reloads it in the page) and `npm run serve:dev` in a second terminal: the server, with an nREPL
server whose port is written to `.nrepl-port`. Connect your editor to it, or evaluate from the
command line:

```sh
scripts/eval '(+ 1 2)'                                        # in the server
scripts/eval -n emogram.server.db '(query "select count(*) from users" [])'
scripts/eval --cljs '(.-title js/document)'                   # in the open browser app
```

Re-evaluating a server function changes the running server straight away; `(user/reset)`
reloads everything that changed on disk.

**With Claude Code**, `.claude/settings.json` adds two hooks: after each edit to a Clojure or
ClojureScript file, clj-kondo checks it and server code is loaded into the running REPL; and
before Claude finishes, lint and the unit tests run if Clojure files changed. `AGENTS.md`
describes the REPL-first way of working that Claude follows.

## Checks

```sh
npx playwright install chromium     # once, before the first end-to-end run
npm test            # unit tests: curve, overlap areas, Gram checks, export; then the server's
npm run test:e2e    # builds, then the whole loop in a real browser, against emogram_test
npm run lint        # clj-kondo
```

The end-to-end tests reset the `emogram_test` database every run.

## How it's built

The server is Clojure (`deps.edn`); the browser app is ClojureScript, compiled by [shadow-cljs](https://github.com/thheller/shadow-cljs) (`shadow-cljs.edn`). Code both use is `.cljc`.

- **Browser app** (`src/emogram/client`): [Reagent](https://reagent-project.github.io/) on React 19. One page,
  with its own addresses for each screen, talking to the server's JSON API.
- **Server** (`src/emogram/server`): Clojure on the JVM, with Ring on Jetty. It serves the JSON
  API under `/api` and the browser app for every other address. Postgres through next.jdbc and
  HikariCP, with plain SQL. `npm run build` makes it one jar, which also runs the admin
  commands (`java -jar target/emogram.jar migrate`).
- **Accounts**: Emogram's own usernames and passwords. Argon2 hashes, database sessions in an
  httpOnly cookie (`src/emogram/server/auth.clj`). Hashes made by the first version still work. Changes must come from Emogram's own pages
  (same-origin check, SameSite cookies, JSON only).
- **Gram logic** shared by the editor, the Overlay and export lives in `src/emogram/gram`
  (monotone curve, chart geometry, overlap areas, Sticky colours, autosave checks) and
  `src/emogram/export` (standalone SVG; PNG, JPG and PDF are drawn from it).
- **Migrations** are SQL files in `drizzle/`, run by `npm run db:migrate`
  (`src/emogram/server/migrate.clj`). The folder and its tracking table come from the first
  version, which used Drizzle; the runner follows the same rules, so a database made by that
  version carries on as it is. Add one with `npm run db:new-migration -- <name>`.
- Fonts are served by Emogram itself, copied from `@fontsource` at build time.

| Who | Page |
| --- | --- |
| Researcher | `/r` Projects · `/r/p/:id` invite link, Interviewees, Primer · `/r/p/:id/overlay` · `/r/p/:id/gram/:gramId` |
| Interviewee | `/invite/:token` join · `/g/:projectId` their Gram (on a phone held upright, the chart scrolls sideways) |
| Everyone | `/` front page · `/sign-in` · `/sign-up` new account · `/y/:year` their Retrogram · `/account/password` password, and deleting your account |

### Compared with the first version

The first version was TypeScript on Next.js (`f48d02c`). Measured on 6 December 2026, against
the remake as first merged (`72dcc3b`) and the current jar.

**Size.** About the same: 3,061 non-blank lines of app code in TypeScript, 3,008 in Clojure and
ClojureScript (tests not counted). Clojure has the router, handlers and sign-in that Next.js
gave the first version, and a docstring on every public function.

**Memory and speed.** Both ran on a Mac against one database: a Project with 30 finished Grams
(450 Stickies). Each got 3,000 requests for the Overlay and 3,000 for the Project list, 20 at a
time. The JVM ran with the Droplet's settings (`-Xmx320m -XX:MaxMetaspaceSize=128m
-XX:+UseSerialGC`).

| | TypeScript (Next.js) | Clojure (JVM) |
| --- | --- | --- |
| Memory, idle | 119 MB | 252 MB |
| Memory, peak under load | 570 MB | 319 MB |
| Memory, 15 s after load | 242 MB | 319 MB |
| Overlay requests a second | 92 | 1,510 |

The JVM costs more when idle, but its settings cap it at roughly 320–450 MB. Next.js has no cap,
and its 570 MB peak would push the 1 GB Droplet into swap. On the Droplet the JVM sits at about
135–145 MB idle (Linux counts memory differently from macOS).

The speed gap is mostly a difference in design. For each Overlay, Next.js builds the whole page
on the server (406 KB of HTML). The Clojure server sends only the data (52 KB), and the browser
draws the page.

## Running with Docker

The `Dockerfile` builds one image that runs anywhere Docker does. On start it brings the
database up to date, then serves the app on port 3000.

**On a Mac without Docker Desktop**, use [Colima](https://github.com/abiosoft/colima) to run
containers. Homebrew's `docker` package is only the command, not the engine that runs containers:

```bash
brew install colima docker docker-compose docker-buildx
colima start                                      # starts the engine (once per boot)
docker context use colima
```

Then point Docker at Homebrew's plugins, so `docker compose` and buildx work, by adding this
to `~/.docker/config.json`:

```json
"cliPluginsExtraDirs": ["/opt/homebrew/lib/docker/cli-plugins"]
```

If you've uninstalled Docker Desktop, also remove `"credsStore": "desktop"` from that file.
Otherwise pulling images fails with `docker-credential-desktop: executable file not found`.
Check with `docker compose version` and `docker buildx version`. Colima shares only your home
folder with containers, so keep the project, and `BACKUP_PATH`, inside it.

**On one machine, with its own database** (`compose.yaml`):

```bash
docker compose up --build -d                      # then open http://localhost:8080
```

Create your Researcher account on the front page. With `RESEARCHER_SIGNUP=off`, use
`docker compose exec app java -jar emogram.jar create-researcher <username> "<Display name>"`.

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
| `RESEARCHER_SIGNUP` | `off` to stop anyone creating a Researcher account at `/sign-up`. |
| `SKIP_MIGRATIONS` | `1` if you run migrations as their own step, e.g. when running several copies. |

Any container host with a Singapore region works (e.g. Google Cloud Run, AWS App Runner or
ECS, Fly.io, Render, DigitalOcean App Platform, or a plain VM). Put it behind https.

## Deploying to a DigitalOcean Droplet

The cheapest way to run Emogram for real is one 1 GB Droplet in Singapore. It runs the app,
its Postgres and the nightly backups with `compose.yaml`, and `compose.prod.yaml` adds
[Caddy](https://caddyserver.com) for https on your domain. GitHub Actions
(`.github/workflows/ci.yml`) tests every push and, on `main`, publishes the image to
`ghcr.io/fatmonky/emogram`, so the Droplet only downloads it.

1. **The image.** Merge to `main` and wait for the CI run to finish. Then, once, on GitHub:
   your profile → Packages → `emogram` → Package settings → change visibility to Public, so
   the Droplet can pull it without a login. (Or keep it private and run `docker login ghcr.io`
   on the Droplet with a token that can read packages.)
2. **The Droplet.** In DigitalOcean: Create → Droplet → region Singapore → Ubuntu 24.04 →
   Basic, Regular, 1 GB → add your SSH key. Note its IP address.
3. **The domain.** Where you bought `emogram.work`, add two DNS records: `A` for `@` and `A`
   for `www`, both pointing at the Droplet's IP. Once they have spread,
   `dig +short emogram.work` shows the IP.
4. **Set up the Droplet** (`ssh root@<ip>`):

   ```bash
   curl -fsSL https://get.docker.com | sh                    # Docker and docker compose
   fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
   echo '/swapfile none swap sw 0 0' >> /etc/fstab            # swap, so 1 GB is enough
   ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw --force enable
   git clone https://github.com/fatmonky/emogram.git /opt/emogram && cd /opt/emogram
   cp docker/production.env.example .env && nano .env         # DOMAIN, POSTGRES_PASSWORD, RESEARCHER_SIGNUP
   docker compose -f compose.yaml -f compose.prod.yaml up -d
   ```

   Open `https://emogram.work`. The first visit can take a minute while Caddy gets the
   certificate. If the domain's DNS is on Cloudflare with its proxy on, set SSL/TLS to
   **Full (strict)**; Flexible gives a redirect loop.

   Then stop logging in as root. Make your own account, still as root (`<you>` is your
   username; the `docker` group lets it run `docker compose` without `sudo`):

   ```bash
   adduser --disabled-password --gecos "" <you> && usermod -aG sudo,docker <you>
   install -d -m 700 -o <you> -g <you> /home/<you>/.ssh
   install -m 600 -o <you> -g <you> /root/.ssh/authorized_keys /home/<you>/.ssh/
   chown -R <you>:<you> /opt/emogram
   passwd <you>                                               # its sudo password
   ```

   Check `ssh <you>@<ip>` and `sudo whoami` work from a second window, then turn off root
   logins:

   ```bash
   printf "PermitRootLogin no\nPasswordAuthentication no\n" > /etc/ssh/sshd_config.d/00-hardening.conf
   sshd -t && systemctl reload ssh
   ```

   If your Mac has many SSH keys and the Droplet says "Too many authentication failures",
   name the key: `ssh -i ~/.ssh/<key> -o IdentitiesOnly=yes <you>@<ip>`.
5. **Updating** after a merge to `main`, once CI has published the new image:

   ```bash
   cd /opt/emogram && git pull
   docker compose -f compose.yaml -f compose.prod.yaml pull
   docker compose -f compose.yaml -f compose.prod.yaml up -d
   ```

   Migrations run as the app starts.

To follow the logs on the Droplet, run
`docker compose -f compose.yaml -f compose.prod.yaml logs -f app`. To create a Researcher,
run the same `docker compose -f compose.yaml -f compose.prod.yaml` with
`exec app java -jar emogram.jar create-researcher <username> "<Name>"`.

**Backups.** The nightly dumps land in `/opt/emogram/backups` on the Droplet. Copy them off it
as well (see Backups above), for example to DigitalOcean Spaces with `rclone`, or turn on
DigitalOcean's Droplet backups. A deleted Project survives in each copy for as long as that
copy is kept. With the defaults, that's up to `BACKUP_KEEP` (14) more days in the nightly
dumps, and up to 4 weeks in Droplet backups.

## Automatic deletion

Each Project is deleted 30 days after it was created or last reset. That covers its invite
link, every Gram and membership, and the accounts of Interviewees who are in no other
Project and have no Retrogram. A Retrogram is deleted the same way, 30 days after it was made
or last reset, and its owner can delete it sooner. Researchers see a day-by-day countdown on each Project and can reset it to 30 days
at any time, or delete the Project straight away. Removing an Interviewee from a Project
deletes their Gram, and their account on the same terms. Interviewees see the date before they join, and at the top of their Gram.

An expired Project disappears from every page at once. The server deletes it within 10
minutes (`src/emogram/server/retention.clj`), or straight away with
`java -jar emogram.jar delete-expired`. The 30 days are set in `src/emogram/gram/retention.cljc`.

## Deleting an account

Anyone can delete their own account from the Account page, after entering their password.
For an Interviewee, that deletes their Gram in every Project they joined. For a Researcher, it
deletes every Project they run, as if it had expired, and the accounts of Interviewees who
are in no other Project. Whoever runs the server can do the same for a Researcher who can't
sign in:

```sh
java -jar emogram.jar delete-researcher <username>   # or: npm run researcher:delete -- <username>
```

On the Droplet, run it in the app container:
`docker compose -f compose.yaml -f compose.prod.yaml exec app java -jar emogram.jar delete-researcher <username>`.

## Deploying without Docker

Any host with Java 21 or later works; it doesn't need Node. Build with `npm run build`, then copy
`target/emogram.jar`, `public/` and `drizzle/` into one folder. Set `APP_ENV=production`,
`DATABASE_URL` (a Singapore-region database) and `APP_URL`, run `java -jar emogram.jar migrate`
from that folder, and start `java -jar emogram.jar`.

## Not done yet

- No lawyer has checked the consent wording (`src/emogram/gram/copy.cljs`) or how long Grams are kept.
- No rate limit on sign-in or sign-up attempts, and no password reset by email (Researchers reset Interviewees' passwords).
- Exports use a system font and a light palette. PDF pages are images, so their text can't be selected. Very long notes are cut off with "…".
