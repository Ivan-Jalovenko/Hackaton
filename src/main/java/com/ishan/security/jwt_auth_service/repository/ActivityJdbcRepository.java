package com.ishan.security.jwt_auth_service.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ActivityJdbcRepository {
    private final JdbcClient jdbc;

    public ActivityJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void create(long eventId, String name, String location, OffsetDateTime start, OffsetDateTime end) {
        jdbc.sql("""
                INSERT INTO activities (event_id, activity_name, activity_location, time_start, time_end)
                VALUES (?, ?, ?, ?, ?)
                """)
                .params(eventId, name, location, start, end)
                .update();
    }

    public List<Activity> findByEventId(long eventId) {
        return jdbc.sql("""
                SELECT event_id, activity_name, activity_location, time_start, time_end
                FROM activities WHERE event_id = ? ORDER BY time_start, time_end, activity_name, activity_location
                """)
                .param(eventId)
                .query(Activity.class)
                .list();
    }

    public record Activity(long eventId, String activityName, String activityLocation,
                           OffsetDateTime timeStart, OffsetDateTime timeEnd) {}
}
