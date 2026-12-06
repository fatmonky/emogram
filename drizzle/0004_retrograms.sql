-- A Retrogram is one person's own Gram for a calendar year, with no Project around it. Any
-- account can make one per year. Like a Project, it's deleted 30 days after it was made or
-- last renewed.
CREATE TABLE "retrograms" (
	"id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
	"user_id" uuid NOT NULL,
	"year" integer NOT NULL,
	"stickies" jsonb DEFAULT '[]'::jsonb NOT NULL,
	"curve_on" boolean DEFAULT false NOT NULL,
	"pins_only" boolean DEFAULT false NOT NULL,
	"created_at" timestamp with time zone DEFAULT now() NOT NULL,
	"updated_at" timestamp with time zone DEFAULT now() NOT NULL,
	"expires_at" timestamp with time zone DEFAULT (now() + interval '30 days') NOT NULL
);
--> statement-breakpoint
ALTER TABLE "retrograms" ADD CONSTRAINT "retrograms_user_id_users_id_fk" FOREIGN KEY ("user_id") REFERENCES "public"."users"("id") ON DELETE cascade ON UPDATE no action;
--> statement-breakpoint
CREATE UNIQUE INDEX "retrograms_user_year" ON "retrograms" USING btree ("user_id","year");
--> statement-breakpoint
CREATE INDEX "retrograms_expires_at" ON "retrograms" USING btree ("expires_at");
