import { sql } from "drizzle-orm";
import {
  boolean,
  integer,
  jsonb,
  pgTable,
  text,
  timestamp,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";
import type { Sticky } from "@/lib/gram/types";
import type { StickyColorMap } from "@/lib/gram/stickyColors";

export const users = pgTable("users", {
  id: uuid("id").primaryKey().defaultRandom(),
  /** Always stored lower-case; sign-in compares lower-case. */
  username: text("username").notNull().unique(),
  displayName: text("display_name").notNull(),
  passwordHash: text("password_hash").notNull(),
  role: text("role", { enum: ["researcher", "interviewee"] }).notNull(),
  /** Set when a Researcher resets the password or a researcher account is created by script. */
  mustChangePassword: boolean("must_change_password").notNull().default(false),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

export const sessions = pgTable("sessions", {
  /** SHA-256 of the cookie token; the raw token never touches the database. */
  id: text("id").primaryKey(),
  userId: uuid("user_id")
    .notNull()
    .references(() => users.id, { onDelete: "cascade" }),
  expiresAt: timestamp("expires_at", { withTimezone: true }).notNull(),
});

export const projects = pgTable("projects", {
  id: uuid("id").primaryKey().defaultRandom(),
  researcherId: uuid("researcher_id")
    .notNull()
    .references(() => users.id, { onDelete: "cascade" }),
  name: text("name").notNull(),
  primer: text("primer").notNull(),
  inviteToken: text("invite_token").notNull().unique(),
  /** The Researcher confirmed that the Project's consent covers Emogram. */
  consentConfirmedAt: timestamp("consent_confirmed_at", { withTimezone: true }).notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

/** An Interviewee who joined a Project through its invite link. */
export const participants = pgTable(
  "participants",
  {
    id: uuid("id").primaryKey().defaultRandom(),
    projectId: uuid("project_id")
      .notNull()
      .references(() => projects.id, { onDelete: "cascade" }),
    userId: uuid("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    colorIndex: integer("color_index").notNull(),
    consentedAt: timestamp("consented_at", { withTimezone: true }).notNull(),
    walkthroughSeenAt: timestamp("walkthrough_seen_at", { withTimezone: true }),
    joinedAt: timestamp("joined_at", { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => [uniqueIndex("participants_project_user").on(t.projectId, t.userId)],
);

export const grams = pgTable(
  "grams",
  {
    id: uuid("id").primaryKey().defaultRandom(),
    projectId: uuid("project_id")
      .notNull()
      .references(() => projects.id, { onDelete: "cascade" }),
    userId: uuid("user_id")
      .notNull()
      .references(() => users.id, { onDelete: "cascade" }),
    startLabel: text("start_label").notNull().default(""),
    stickies: jsonb("stickies").$type<Sticky[]>().notNull().default(sql`'[]'::jsonb`),
    curveOn: boolean("curve_on").notNull().default(false),
    pinsOnly: boolean("pins_only").notNull().default(false),
    /** The Researcher's colours for individual Stickies (id → colour). Kept apart from
     *  `stickies` so the Interviewee's autosave never touches them. */
    stickyColors: jsonb("sticky_colors").$type<StickyColorMap>().notNull().default(sql`'{}'::jsonb`),
    /** The Researcher sees a Gram only while it is "done". */
    status: text("status", { enum: ["draft", "done"] }).notNull().default("draft"),
    doneAt: timestamp("done_at", { withTimezone: true }),
    updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => [uniqueIndex("grams_project_user").on(t.projectId, t.userId)],
);

export type User = typeof users.$inferSelect;
export type Project = typeof projects.$inferSelect;
export type Participant = typeof participants.$inferSelect;
export type Gram = typeof grams.$inferSelect;
