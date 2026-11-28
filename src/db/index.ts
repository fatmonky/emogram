import "server-only";
import { drizzle } from "drizzle-orm/postgres-js";
import postgres from "postgres";
import * as schema from "./schema";

function connect() {
  const url = process.env.DATABASE_URL;
  if (!url) throw new Error("DATABASE_URL is not set. Copy .env.example to .env.local.");
  return drizzle(postgres(url, { max: 10 }), { schema });
}

// Reuse one pool across hot reloads in development.
const g = globalThis as unknown as { __emogramDb?: ReturnType<typeof connect> };
export const db = g.__emogramDb ?? connect();
if (process.env.NODE_ENV !== "production") g.__emogramDb = db;

export { schema };
