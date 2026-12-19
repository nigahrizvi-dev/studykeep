-- =====================================================================
-- StudyKeep  |  02_security_and_functions.sql
-- Run second. Safe to run twice (CREATE OR REPLACE everywhere).
--
-- The golden rule: the app never touches a table directly. Every table
-- has Row Level Security switched on and NO policy, so direct reads and
-- writes with the anon key are refused. The app calls the public
-- functions at the bottom of this file (RPC), and each one checks who is
-- signed in before it reads or saves anything.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. Lock every table
-- ---------------------------------------------------------------------
ALTER TABLE profiles   ENABLE ROW LEVEL SECURITY;
ALTER TABLE categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE notes      ENABLE ROW LEVEL SECURITY;
ALTER TABLE note_items ENABLE ROW LEVEL SECURITY;
-- No lookup lists in StudyKeep, so no table gets a read policy.

-- ---------------------------------------------------------------------
-- 2. Private helpers (the app cannot call anything in this schema)
-- ---------------------------------------------------------------------
CREATE SCHEMA IF NOT EXISTS app_private;
REVOKE ALL ON SCHEMA app_private FROM PUBLIC;
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        EXECUTE 'REVOKE ALL ON SCHEMA app_private FROM anon, authenticated';
    END IF;
END $$;

-- One growing number for every saved change. A computer asks for
-- "everything after the last number I saw", which is how sync works.
CREATE SEQUENCE IF NOT EXISTS app_private.sync_seq;

-- Returns the signed-in user's id if their role is one of p_roles,
-- otherwise stops with a message written for the user.
CREATE OR REPLACE FUNCTION app_private.require_role(VARIADIC p_roles TEXT[])
RETURNS UUID LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path = public AS $$
DECLARE
    me UUID := auth.uid();
    p  profiles%ROWTYPE;
BEGIN
    IF me IS NULL THEN
        RAISE EXCEPTION 'Please sign in again.' USING ERRCODE = '28000';
    END IF;
    SELECT * INTO p FROM profiles WHERE id = me;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Your account is not set up yet. Please sign in again.' USING ERRCODE = '28000';
    END IF;
    IF p.status <> 'ACTIVE' THEN
        RAISE EXCEPTION 'This account is blocked. Please contact your administrator.';
    END IF;
    IF NOT (p.role = ANY (p_roles)) THEN
        RAISE EXCEPTION 'You do not have permission to do this.';
    END IF;
    RETURN me;
END $$;

-- Copies sign-up data (name, email) into profiles when Supabase Auth
-- creates a user. The app sends the name as user metadata "full_name".
CREATE OR REPLACE FUNCTION app_private.handle_new_user()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
BEGIN
    INSERT INTO profiles (id, full_name, email)
    VALUES (NEW.id,
            LEFT(TRIM(COALESCE(NEW.raw_user_meta_data ->> 'full_name', '')), 80),
            COALESCE(NEW.email, ''))
    ON CONFLICT (id) DO NOTHING;
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION app_private.handle_new_user();

-- A note as JSON, in the shape the app reads (snake_case field names).
CREATE OR REPLACE FUNCTION app_private.note_json(n notes)
RETURNS JSONB LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
    SELECT jsonb_build_object(
        'id', n.id, 'owner_id', n.owner_id, 'category_id', n.category_id,
        'title', n.title, 'text', n.body, 'checklist', n.is_checklist, 'pinned', n.pinned,
        'created_at', n.created_at, 'updated_at', n.updated_at, 'deleted', n.deleted, 'seq', n.seq,
        'deadline_at', n.deadline_at, 'deadline_timed', n.deadline_timed,
        'reminder_at', n.reminder_at, 'second_reminder_at', n.second_reminder_at,
        'reminder_choice', n.reminder_choice, 'reminder_clamped', n.reminder_clamped,
        'reminder_state', n.reminder_state,
        'items', COALESCE((SELECT jsonb_agg(jsonb_build_object('id', i.item_id, 'text', i.text, 'done', i.done)
                                            ORDER BY i.position)
                           FROM note_items i WHERE i.note_id = n.id), '[]'::jsonb))
$$;

CREATE OR REPLACE FUNCTION app_private.category_json(c categories)
RETURNS JSONB LANGUAGE sql STABLE SECURITY DEFINER SET search_path = public AS $$
    SELECT jsonb_build_object('id', c.id, 'owner_id', c.owner_id, 'name', c.name,
                              'updated_at', c.updated_at, 'deleted', c.deleted, 'seq', c.seq)
$$;

-- Keeps a value only if it is in the allowed list (same lists as the CHECKs).
CREATE OR REPLACE FUNCTION app_private.pick(p_value TEXT, p_allowed TEXT[], p_default TEXT)
RETURNS TEXT LANGUAGE sql IMMUTABLE AS $$
    SELECT CASE WHEN p_value = ANY (p_allowed) THEN p_value ELSE p_default END
$$;

-- ---------------------------------------------------------------------
-- 3. Public functions the app calls
-- ---------------------------------------------------------------------

-- Who am I? Name, email, role, status and saved colour theme.
CREATE OR REPLACE FUNCTION get_my_profile()
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE me UUID; result JSONB;
BEGIN
    me := app_private.require_role('STUDENT');
    SELECT jsonb_build_object('id', id, 'full_name', full_name, 'email', email,
                              'role', role, 'status', status, 'theme', theme)
      INTO result FROM profiles WHERE id = me;
    RETURN result;
END $$;

-- Saves the colour theme, so it follows the student to other computers.
CREATE OR REPLACE FUNCTION set_my_theme(p_theme TEXT)
RETURNS VOID LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE me UUID;
BEGIN
    me := app_private.require_role('STUDENT');
    IF p_theme IS NULL OR p_theme NOT IN ('LAVENDER', 'MINT', 'PEACH', 'CANDY',
                                          'GRAPHITE', 'COCOA', 'TEAL', 'MIDNIGHT') THEN
        RAISE EXCEPTION 'Unknown colour theme.';
    END IF;
    UPDATE profiles SET theme = p_theme WHERE id = me;
END $$;

-- Two-way sync for one student, in one transaction.
--   p_since       the last seq this computer has seen
--   p_notes       notes changed on this computer and not uploaded yet
--   p_categories  categories changed on this computer and not uploaded yet
-- A pushed record is saved only if its updated_at is newer than the saved
-- one (last save wins). A record that belongs to another student is
-- ignored, even if the id is reused. Returns
--   { seq, notes: [...], categories: [...] }
-- with everything of this student newer than p_since, plus the winning
-- version of every record that was pushed.
-- Bad values are cleaned up instead of refused: one bad note must never
-- stop all the student's other notes from syncing.
CREATE OR REPLACE FUNCTION sync_changes(p_since BIGINT, p_notes JSONB, p_categories JSONB)
RETURNS JSONB LANGUAGE plpgsql SECURITY DEFINER SET search_path = public AS $$
DECLARE
    me           UUID;
    r            JSONB;
    rec_id       UUID;
    rec_updated  BIGINT;
    cur_owner    UUID;
    cur_updated  BIGINT;
    cat_id       UUID;
    pushed_notes UUID[] := '{}';
    pushed_cats  UUID[] := '{}';
    since        BIGINT := COALESCE(p_since, 0);
    max_seq      BIGINT;
BEGIN
    me := app_private.require_role('STUDENT');

    -- One sync at a time per student, so the seq numbers this student
    -- sees always arrive in order (two laptops syncing at once wait here).
    PERFORM pg_advisory_xact_lock(hashtextextended(me::text, 0));

    -- ---------- categories first (notes may point at a new one) ----------
    FOR r IN SELECT * FROM jsonb_array_elements(
                 CASE WHEN jsonb_typeof(p_categories) = 'array' THEN p_categories ELSE '[]'::jsonb END)
    LOOP
        BEGIN
            rec_id := (r ->> 'id')::UUID;
        EXCEPTION WHEN others THEN
            CONTINUE;                                   -- not a valid id: skip it
        END;
        CONTINUE WHEN rec_id IS NULL;
        rec_updated := COALESCE((r ->> 'updated_at')::BIGINT, 0);
        pushed_cats := pushed_cats || rec_id;

        SELECT owner_id, updated_at INTO cur_owner, cur_updated FROM categories WHERE id = rec_id FOR UPDATE;
        IF NOT FOUND THEN
            INSERT INTO categories (id, owner_id, name, updated_at, deleted, seq)
            VALUES (rec_id, me,
                    COALESCE(NULLIF(LEFT(TRIM(COALESCE(r ->> 'name', '')), 60), ''), 'Untitled'),
                    rec_updated, COALESCE((r ->> 'deleted')::BOOLEAN, FALSE),
                    nextval('app_private.sync_seq'));
        ELSIF cur_owner = me AND rec_updated > cur_updated THEN
            UPDATE categories
               SET name = COALESCE(NULLIF(LEFT(TRIM(COALESCE(r ->> 'name', '')), 60), ''), name),
                   updated_at = rec_updated,
                   deleted = COALESCE((r ->> 'deleted')::BOOLEAN, FALSE),
                   seq = nextval('app_private.sync_seq')
             WHERE id = rec_id;
        END IF;                                         -- someone else's id, or older: ignored
    END LOOP;

    -- ---------- notes ----------
    FOR r IN SELECT * FROM jsonb_array_elements(
                 CASE WHEN jsonb_typeof(p_notes) = 'array' THEN p_notes ELSE '[]'::jsonb END)
    LOOP
        BEGIN
            rec_id := (r ->> 'id')::UUID;
            cat_id := (r ->> 'category_id')::UUID;
        EXCEPTION WHEN others THEN
            CONTINUE;
        END;
        CONTINUE WHEN rec_id IS NULL;
        rec_updated := COALESCE((r ->> 'updated_at')::BIGINT, 0);
        pushed_notes := pushed_notes || rec_id;

        -- a note can only sit in one of this student's own categories
        IF cat_id IS NOT NULL AND NOT EXISTS
               (SELECT 1 FROM categories WHERE id = cat_id AND owner_id = me AND NOT deleted) THEN
            cat_id := NULL;
        END IF;

        SELECT owner_id, updated_at INTO cur_owner, cur_updated FROM notes WHERE id = rec_id FOR UPDATE;
        IF FOUND AND (cur_owner <> me OR rec_updated <= cur_updated) THEN
            CONTINUE;                                   -- someone else's id, or older: ignored
        END IF;

        INSERT INTO notes (id, owner_id, category_id, title, body, is_checklist, pinned,
                           created_at, updated_at, deleted, seq,
                           deadline_at, deadline_timed, reminder_at, second_reminder_at,
                           reminder_choice, reminder_clamped, reminder_state)
        VALUES (rec_id, me, cat_id,
                LEFT(TRIM(COALESCE(r ->> 'title', '')), 200),
                LEFT(COALESCE(r ->> 'text', ''), 20000),
                COALESCE((r ->> 'checklist')::BOOLEAN, FALSE),
                COALESCE((r ->> 'pinned')::BOOLEAN, FALSE),
                COALESCE((r ->> 'created_at')::BIGINT, rec_updated),
                rec_updated,
                COALESCE((r ->> 'deleted')::BOOLEAN, FALSE),
                nextval('app_private.sync_seq'),
                COALESCE((r ->> 'deadline_at')::BIGINT, 0),
                COALESCE((r ->> 'deadline_timed')::BOOLEAN, FALSE),
                COALESCE((r ->> 'reminder_at')::BIGINT, 0),
                COALESCE((r ->> 'second_reminder_at')::BIGINT, 0),
                app_private.pick(r ->> 'reminder_choice',
                    ARRAY['AUTO','AT_DEADLINE','ONE_HOUR_BEFORE','THREE_HOURS_BEFORE','MORNING_OF_DAY','ONE_DAY_BEFORE'],
                    'AUTO'),
                COALESCE((r ->> 'reminder_clamped')::BOOLEAN, FALSE),
                app_private.pick(r ->> 'reminder_state',
                    ARRAY['NONE','SUGGESTED','ACCEPTED','DISMISSED','DONE'], 'NONE'))
        ON CONFLICT (id) DO UPDATE SET
                category_id = EXCLUDED.category_id, title = EXCLUDED.title, body = EXCLUDED.body,
                is_checklist = EXCLUDED.is_checklist, pinned = EXCLUDED.pinned,
                updated_at = EXCLUDED.updated_at, deleted = EXCLUDED.deleted, seq = EXCLUDED.seq,
                deadline_at = EXCLUDED.deadline_at, deadline_timed = EXCLUDED.deadline_timed,
                reminder_at = EXCLUDED.reminder_at, second_reminder_at = EXCLUDED.second_reminder_at,
                reminder_choice = EXCLUDED.reminder_choice, reminder_clamped = EXCLUDED.reminder_clamped,
                reminder_state = EXCLUDED.reminder_state;

        -- checklist lines: replace them all with the pushed list, in order
        DELETE FROM note_items WHERE note_id = rec_id;
        IF jsonb_typeof(r -> 'items') = 'array' THEN
            INSERT INTO note_items (note_id, item_id, position, text, done)
            SELECT rec_id, LEFT(it.value ->> 'id', 100), MIN(it.ordinality)::INT,
                   MIN(LEFT(TRIM(it.value ->> 'text'), 500)),
                   BOOL_OR(COALESCE((it.value ->> 'done')::BOOLEAN, FALSE))
              FROM jsonb_array_elements(r -> 'items') WITH ORDINALITY AS it(value, ordinality)
             WHERE COALESCE(it.value ->> 'id', '') <> ''
               AND COALESCE(TRIM(it.value ->> 'text'), '') <> ''
             GROUP BY LEFT(it.value ->> 'id', 100);      -- a repeated id keeps its first line
        END IF;
    END LOOP;

    -- ---------- answer ----------
    SELECT GREATEST(since,
                    COALESCE((SELECT MAX(seq) FROM notes WHERE owner_id = me), 0),
                    COALESCE((SELECT MAX(seq) FROM categories WHERE owner_id = me), 0))
      INTO max_seq;

    RETURN jsonb_build_object(
        'seq', max_seq,
        'notes', COALESCE((SELECT jsonb_agg(app_private.note_json(n))
                             FROM notes n
                            WHERE n.owner_id = me AND (n.seq > since OR n.id = ANY (pushed_notes))), '[]'::jsonb),
        'categories', COALESCE((SELECT jsonb_agg(app_private.category_json(c))
                                  FROM categories c
                                 WHERE c.owner_id = me AND (c.seq > since OR c.id = ANY (pushed_cats))), '[]'::jsonb));
END $$;

-- ---------------------------------------------------------------------
-- 4. Who may call what
-- ---------------------------------------------------------------------
REVOKE ALL ON FUNCTION app_private.require_role(TEXT[])      FROM PUBLIC;
REVOKE ALL ON FUNCTION app_private.handle_new_user()         FROM PUBLIC;
REVOKE ALL ON FUNCTION app_private.note_json(notes)          FROM PUBLIC;
REVOKE ALL ON FUNCTION app_private.category_json(categories) FROM PUBLIC;
REVOKE ALL ON FUNCTION get_my_profile()                      FROM PUBLIC;
REVOKE ALL ON FUNCTION set_my_theme(TEXT)                    FROM PUBLIC;
REVOKE ALL ON FUNCTION sync_changes(BIGINT, JSONB, JSONB)    FROM PUBLIC;

DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE 'REVOKE ALL ON FUNCTION get_my_profile() FROM anon';
        EXECUTE 'REVOKE ALL ON FUNCTION set_my_theme(TEXT) FROM anon';
        EXECUTE 'REVOKE ALL ON FUNCTION sync_changes(BIGINT, JSONB, JSONB) FROM anon';
        EXECUTE 'GRANT EXECUTE ON FUNCTION get_my_profile() TO authenticated';
        EXECUTE 'GRANT EXECUTE ON FUNCTION set_my_theme(TEXT) TO authenticated';
        EXECUTE 'GRANT EXECUTE ON FUNCTION sync_changes(BIGINT, JSONB, JSONB) TO authenticated';
    END IF;
END $$;
