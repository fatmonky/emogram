# Emogram: one image that runs anywhere Docker does (a laptop, a VM, or a container host).
# Needs a Postgres database, given as DATABASE_URL. See README "Running with Docker".

# ---- 1. The browser app: ClojureScript, compiled by shadow-cljs (Node plus Java) ----
FROM node:24-slim AS app
WORKDIR /app
# shadow-cljs 3 needs Java 21 or later: take Java 25 from the official Temurin image.
COPY --from=eclipse-temurin:25-jre /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk \
    PATH=/opt/java/openjdk/bin:$PATH
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY shadow-cljs.edn ./
COPY scripts ./scripts
COPY src ./src
COPY test ./test
COPY public ./public
RUN node scripts/copy-fonts.js \
 && npx shadow-cljs release app \
 && rm -rf public/js/cljs-runtime

# ---- 2. The server: Clojure, built into one jar ----
FROM clojure:temurin-25-tools-deps AS server
WORKDIR /app
COPY deps.edn build.clj ./
RUN clojure -P && clojure -P -T:build
COPY resources ./resources
COPY src ./src
RUN clojure -T:build uber

# ---- 3. The small image that runs: a Java runtime, the jar, and the app's files ----
FROM eclipse-temurin:25-jre AS run
WORKDIR /app
RUN useradd --system --uid 10001 --home-dir /app emogram
ENV APP_ENV=production \
    PORT=3000 \
    JAVA_OPTS="-XX:MaxRAMPercentage=75"
COPY --from=server --chown=emogram:emogram /app/target/emogram.jar ./emogram.jar
COPY --from=app --chown=emogram:emogram /app/public ./public
COPY --chown=emogram:emogram drizzle ./drizzle
COPY --chown=emogram:emogram docker/entrypoint.sh ./
USER emogram
EXPOSE 3000
# No curl in this image: ask over bash's /dev/tcp for the sign-in page.
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/$PORT && printf "GET /sign-in HTTP/1.0\r\nHost: localhost\r\n\r\n" >&3 && head -n 1 <&3 | grep -q " 200 "'
ENTRYPOINT ["sh", "./entrypoint.sh"]
