import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  // Every Emogram page depends on who is signed in, so we use the request-time
  // rendering model rather than Cache Components.
  cacheComponents: false,
  serverExternalPackages: ["@node-rs/argon2"],
  // A self-contained server in .next/standalone, which the Docker image runs.
  output: "standalone",
  // The end-to-end tests run a second dev server, which needs its own build folder.
  distDir: process.env.NEXT_DIST_DIR || ".next",
};

export default nextConfig;
