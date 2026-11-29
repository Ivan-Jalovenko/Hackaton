package com.ishan.security.jwt_auth_service.repository;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read-only account search used when the host picks people for an event. */
@Repository
public class UserSearchJdbcRepository {
    private final JdbcClient jdbc;

    public UserSearchJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Finds accounts by (part of) their name or email. The caller is excluded so the
     * host never has to look at their own row, and results stop at {@code limit}.
     */
    public List<FoundUser> search(String query, long excludeUserId, int limit) {
        String pattern = "%" + query.toLowerCase() + "%";
        return jdbc.sql("""
                SELECT user_id, name, email
                FROM users
                WHERE user_id <> ?
                  AND (LOWER(name) LIKE ? OR LOWER(email) LIKE ?)
                ORDER BY name, email
                LIMIT ?
                """)
                .params(excludeUserId, pattern, pattern, limit)
                .query(FoundUser.class)
                .list();
    }

    public record FoundUser(long userId, String name, String email) {}
}
