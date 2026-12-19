-- =====================================================================
-- StudyKeep  |  01_tables.sql
-- Run first in Supabase > SQL Editor. Safe to run twice.
--
-- Notes and categories get their ids on the computer (UUIDs), not from a
-- SERIAL, because StudyKeep works offline: a note written on the train
-- needs an id before the server has ever seen it.
-- Times are epoch milliseconds (BIGINT), the same numbers the app uses.
-- =====================================================================

-- ---------------------------------------------------------------------
-- profiles: one row per Supabase Auth user (same UUID as auth.users).
-- Passwords stay in Supabase Auth, never here.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS profiles (
    id          UUID PRIMARY KEY REFERENCES auth.users (id) ON DELETE CASCADE,
    full_name   TEXT        NOT NULL DEFAULT '',
    email       TEXT        NOT NULL DEFAULT '',
    role        TEXT        NOT NULL DEFAULT 'STUDENT',
    status      TEXT        NOT NULL DEFAULT 'ACTIVE',
    theme       TEXT        NOT NULL DEFAULT 'LAVENDER',
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT profiles_role_check   CHECK (role IN ('STUDENT')),
    CONSTRAINT profiles_status_check CHECK (status IN ('ACTIVE', 'BLOCKED')),
    CONSTRAINT profiles_theme_check  CHECK (theme IN ('LAVENDER', 'MINT', 'PEACH', 'CANDY',
                                                      'GRAPHITE', 'COCOA', 'TEAL', 'MIDNIGHT')),
    CONSTRAINT profiles_name_length  CHECK (char_length(full_name) <= 80)
);

-- ---------------------------------------------------------------------
-- categories: a student's own folders ("Physics", "Maths").
-- Deleted categories are kept as tombstones (deleted = TRUE) so the
-- delete reaches the student's other computers.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categories (
    id          UUID    PRIMARY KEY,
    owner_id    UUID    NOT NULL REFERENCES profiles (id) ON DELETE CASCADE,
    name        TEXT    NOT NULL,
    updated_at  BIGINT  NOT NULL,
    deleted     BOOLEAN NOT NULL DEFAULT FALSE,
    seq         BIGINT  NOT NULL,
    CONSTRAINT categories_name_length CHECK (char_length(name) BETWEEN 1 AND 60)
);
CREATE INDEX IF NOT EXISTS categories_owner_seq_idx ON categories (owner_id, seq);

-- ---------------------------------------------------------------------
-- notes: a normal note or a checklist (its lines are in note_items).
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notes (
    id                  UUID    PRIMARY KEY,
    owner_id            UUID    NOT NULL REFERENCES profiles (id) ON DELETE CASCADE,
    category_id         UUID    REFERENCES categories (id) ON DELETE SET NULL,
    title               TEXT    NOT NULL DEFAULT '',
    body                TEXT    NOT NULL DEFAULT '',
    is_checklist        BOOLEAN NOT NULL DEFAULT FALSE,
    pinned              BOOLEAN NOT NULL DEFAULT FALSE,
    created_at          BIGINT  NOT NULL,
    updated_at          BIGINT  NOT NULL,
    deleted             BOOLEAN NOT NULL DEFAULT FALSE,
    seq                 BIGINT  NOT NULL,
    -- deadline and reminders (0 = none)
    deadline_at         BIGINT  NOT NULL DEFAULT 0,
    deadline_timed      BOOLEAN NOT NULL DEFAULT FALSE,
    reminder_at         BIGINT  NOT NULL DEFAULT 0,
    second_reminder_at  BIGINT  NOT NULL DEFAULT 0,
    reminder_choice     TEXT    NOT NULL DEFAULT 'AUTO',
    reminder_clamped    BOOLEAN NOT NULL DEFAULT FALSE,
    reminder_state      TEXT    NOT NULL DEFAULT 'NONE',
    CONSTRAINT notes_title_length CHECK (char_length(title) <= 200),
    CONSTRAINT notes_body_length  CHECK (char_length(body) <= 20000),
    CONSTRAINT notes_reminder_choice_check CHECK (reminder_choice IN
        ('AUTO', 'AT_DEADLINE', 'ONE_HOUR_BEFORE', 'THREE_HOURS_BEFORE', 'MORNING_OF_DAY', 'ONE_DAY_BEFORE')),
    CONSTRAINT notes_reminder_state_check CHECK (reminder_state IN
        ('NONE', 'SUGGESTED', 'ACCEPTED', 'DISMISSED', 'DONE'))
);
CREATE INDEX IF NOT EXISTS notes_owner_seq_idx ON notes (owner_id, seq);

-- ---------------------------------------------------------------------
-- note_items: the lines of a checklist note, in order.
-- item_id is made on the computer, so a tick syncs to the right line.
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS note_items (
    note_id   UUID    NOT NULL REFERENCES notes (id) ON DELETE CASCADE,
    item_id   TEXT    NOT NULL,
    position  INT     NOT NULL,
    text      TEXT    NOT NULL,
    done      BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (note_id, item_id),
    CONSTRAINT note_items_text_length CHECK (char_length(text) BETWEEN 1 AND 500)
);
