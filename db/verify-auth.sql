-- Read-only checks for the Neon SQL Editor after exercising Swagger locally.
-- Passwords, token values and token hashes are intentionally excluded.

SELECT 'users' AS table_name, COUNT(*) AS row_count FROM users
UNION ALL
SELECT 'email_verification_tokens', COUNT(*) FROM email_verification_tokens
UNION ALL
SELECT 'password_reset_tokens', COUNT(*) FROM password_reset_tokens
UNION ALL
SELECT 'refresh_tokens', COUNT(*) FROM refresh_tokens;

-- Register: email_verified is false. Open the console link: it becomes true.
-- Log in: last_login is set. Restart the application: this row remains.
SELECT user_id, name, email, role, email_verified, created_at, last_login,
       last_verification_email_sent, last_password_reset_email_sent
FROM users
ORDER BY user_id DESC
LIMIT 20;

SELECT u.email, t.used, t.created_at, t.expires_at
FROM email_verification_tokens t
JOIN users u ON u.user_id = t.user_id
ORDER BY t.token_id DESC
LIMIT 20;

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
