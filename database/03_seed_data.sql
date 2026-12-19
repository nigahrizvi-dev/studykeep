-- =====================================================================
-- StudyKeep  |  03_seed_data.sql
-- Run third. Safe to run twice.
--
-- StudyKeep has no shared starting lists: every student makes their own
-- categories in the app. This file only repairs accounts that were
-- created before 02_security_and_functions.sql was run (they have an
-- auth user but no profile row, so every call would say "not set up").
-- =====================================================================

INSERT INTO profiles (id, full_name, email)
SELECT u.id,
       LEFT(TRIM(COALESCE(u.raw_user_meta_data ->> 'full_name', '')), 80),
       COALESCE(u.email, '')
  FROM auth.users u
 WHERE NOT EXISTS (SELECT 1 FROM profiles p WHERE p.id = u.id);

-- To block a student (they can no longer sign in to their notes):
--   UPDATE profiles SET status = 'BLOCKED' WHERE email = 'student@example.com';
-- To unblock:
--   UPDATE profiles SET status = 'ACTIVE'  WHERE email = 'student@example.com';
