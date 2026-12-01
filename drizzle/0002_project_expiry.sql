-- Each Project, with everything in it, is deleted when it expires (30 days after it was
-- created or last renewed). Projects that already exist get 30 days from this migration.
ALTER TABLE "projects" ADD COLUMN "expires_at" timestamp with time zone DEFAULT (now() + interval '30 days') NOT NULL;
--> statement-breakpoint
CREATE INDEX "projects_expires_at" ON "projects" USING btree ("expires_at");
