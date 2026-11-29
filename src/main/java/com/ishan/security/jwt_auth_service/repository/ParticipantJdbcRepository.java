package com.ishan.security.jwt_auth_service.repository;

import java.util.List;

import org.springframework.dao.DuplicateKeyException;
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

    /** Participants of an event together with the display name of their account. */
    public List<ParticipantProfile> findProfilesByEventId(long eventId) {
        return jdbc.sql("""
                SELECT p.event_id, p.user_id, p.role, u.name, u.email
                FROM participants p
                JOIN users u ON u.user_id = p.user_id
                WHERE p.event_id = ?
                ORDER BY p.user_id
                """)
                .param(eventId)
                .query(ParticipantProfile.class)
                .list();
    }

    /**
     * Adds the event to the user's own list. Idempotent: a second call keeps the
     * existing role, so a host stays a host and nobody is added twice.
     */
    public boolean join(long eventId, long userId) {
        if (isParticipant(eventId, userId)) {
            return false;
        }
        try {
            jdbc.sql("""
                    INSERT INTO participants (event_id, user_id, role) VALUES (?, ?, CAST('Participant' AS "Roles"))
                    """)
                    .params(eventId, userId)
                    .update();
            return true;
        } catch (DuplicateKeyException alreadyJoined) {
            return false;
        }
    }

    /** Removes the event from one user's list only; the event itself is untouched. */
    public boolean leave(long eventId, long userId) {
        return jdbc.sql("DELETE FROM participants WHERE event_id = ? AND user_id = ?")
                .params(eventId, userId)
                .update() > 0;
    }

    public boolean isParticipant(long eventId, long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM participants WHERE event_id = ? AND user_id = ?)")
                .params(eventId, userId)
                .query(Boolean.class)
                .single();
    }

    /** True when the account holds the host role on the event. */
    public boolean isHost(long eventId, long userId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM participants
                               WHERE event_id = ? AND user_id = ? AND role = CAST('Host' AS "Roles"))
                """)
                .params(eventId, userId)
                .query(Boolean.class)
                .single();
    }

    /** The creator is recorded on the event itself, so the role can be changed safely. */
    public boolean isCreator(long eventId, long userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM events WHERE event_id = ? AND created_by = ?)")
                .params(eventId, userId)
                .query(Boolean.class)
                .single();
    }

    /** Adds the account with the given role, or moves an existing member to it. */
    public void assign(long eventId, long userId, Role role) {
        int updated = jdbc.sql("""
                UPDATE participants SET role = CAST(? AS "Roles") WHERE event_id = ? AND user_id = ?
                """)
                .params(role.name(), eventId, userId)
                .update();
        if (updated == 0) {
            add(eventId, userId, role);
        }
    }

    public enum Role { Host, Coordinator, Participant }

    public record Participant(long eventId, long userId, Role role) {}

    public record ParticipantProfile(long eventId, long userId, Role role, String name, String email) {}
}
