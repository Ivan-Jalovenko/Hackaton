package com.ishan.security.jwt_auth_service.repository;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ParticipantJdbcRepository {
    private final JdbcClient jdbc;

    public ParticipantJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void add(long eventId, long userId, Role role) {
        jdbc.sql("""
                INSERT INTO participants (event_id, user_id, role) VALUES (?, ?, CAST(? AS "Roles"))
                """)
                .params(eventId, userId, role.name())
                .update();
    }

    public List<Participant> findByEventId(long eventId) {
        return jdbc.sql("SELECT event_id, user_id, role FROM participants WHERE event_id = ? ORDER BY user_id")
                .param(eventId)
                .query(Participant.class)
                .list();
    }

    public enum Role { Host, Coordinator, Participant }

    public record Participant(long eventId, long userId, Role role) {}
}
