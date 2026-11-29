package com.ishan.security.jwt_auth_service.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class EventJdbcRepository {
    private static final String SELECT_COLUMNS =
            "SELECT event_id, event_name, event_description, help_contact, created_by";
    private static final String SELECT_COLUMNS_E =
            "SELECT e.event_id, e.event_name, e.event_description, e.help_contact, e.created_by";

    private final JdbcClient jdbc;

    public EventJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long create(String name, String description, String helpContact, Long createdBy) {
        var keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO events (event_name, event_description, help_contact, created_by)
                VALUES (?, ?, ?, ?)
                """)
                .param(1, name)
                .param(2, description)
                .param(3, helpContact)
                .param(4, createdBy)
                .update(keys, "event_id");
        return keys.getKey().longValue();
    }

    public List<Event> findAll() {
        return jdbc.sql(SELECT_COLUMNS + " FROM events ORDER BY event_id")
                .query(Event.class)
                .list();
    }

    /**
     * The events a user keeps in their own list. Membership is the single source of
     * truth: the creator is stored as `Host`, everybody who added the event is a
     * `Participant`, so both see it and nobody else does.
     */
    public List<Event> findByParticipant(long userId) {
        return jdbc.sql(SELECT_COLUMNS_E + """
                 FROM events e
                JOIN participants p ON p.event_id = e.event_id
                WHERE p.user_id = ?
                ORDER BY e.event_id
                """)
                .param(userId)
                .query(Event.class)
                .list();
    }

    public Optional<Event> findById(long eventId) {
        return jdbc.sql(SELECT_COLUMNS + " FROM events WHERE event_id = ?")
                .param(eventId)
                .query(Event.class)
                .optional();
    }

    public boolean update(long eventId, String name, String description, String helpContact) {
        return jdbc.sql("""
                UPDATE events
                SET event_name = ?,
                    event_description = COALESCE(?, event_description),
                    help_contact = COALESCE(?, help_contact)
                WHERE event_id = ?
                """)
                .params(name, description, helpContact, eventId)
                .update() > 0;
    }

    public boolean delete(long eventId) {
        return jdbc.sql("DELETE FROM events WHERE event_id = ?")
                .param(eventId)
                .update() > 0;
    }

    public record Event(long eventId, String eventName, String eventDescription, String helpContact,
            Long createdBy) {}
}
