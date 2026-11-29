-- Read-only checks for the Neon SQL Editor after exercising the app locally.
-- Passwords, token values and token hashes are intentionally excluded.

SELECT 'users' AS table_name, COUNT(*) AS row_count FROM users
UNION ALL
SELECT 'password_reset_tokens', COUNT(*) FROM password_reset_tokens
UNION ALL
SELECT 'refresh_tokens', COUNT(*) FROM refresh_tokens
UNION ALL
SELECT 'events', COUNT(*) FROM events
UNION ALL
SELECT 'activities', COUNT(*) FROM activities
UNION ALL
SELECT 'participants', COUNT(*) FROM participants;

-- Register and log in: the row appears here immediately, with email_verified true.
-- Restart the application: this row remains.
SELECT user_id, name, email, role, email_verified, created_at, last_login,
       last_password_reset_email_sent
FROM users
ORDER BY user_id DESC
LIMIT 20;

-- Create an event in the UI: one event row, one activity row and one Host participant.
SELECT e.event_id, e.event_name, e.help_contact, e.created_by,
       COUNT(a.activity_id) AS activities
FROM events e
LEFT JOIN activities a ON a.event_id = e.event_id
GROUP BY e.event_id, e.event_name, e.help_contact, e.created_by
ORDER BY e.event_id DESC;

SELECT e.event_name, a.activity_name, a.activity_location, a.time_start, a.time_end
FROM activities a
JOIN events e ON e.event_id = a.event_id
ORDER BY a.event_id DESC, a.time_start
LIMIT 30;

SELECT p.event_id, u.email, u.name, p.role,
       CASE WHEN e.created_by = p.user_id THEN 'creator' ELSE '' END AS ownership
FROM participants p
JOIN users u ON u.user_id = p.user_id
LEFT JOIN events e ON e.event_id = p.event_id
ORDER BY p.event_id DESC, p.user_id;

-- Log in: an unrevoked session appears. Refresh/logout: the old session is revoked.
SELECT u.email, t.revoked, t.created_at, t.expires_at
FROM refresh_tokens t
LEFT JOIN users u ON u.user_id = t.user_user_id
ORDER BY t.token_id DESC
LIMIT 20;

SELECT u.email, t.used, t.created_at, t.expires_at
FROM password_reset_tokens t
JOIN users u ON u.user_id = t.user_user_id
ORDER BY t.token_id DESC
LIMIT 20;
