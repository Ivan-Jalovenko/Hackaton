package com.ishan.security.jwt_auth_service.repository;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ActivityJdbcRepository {
    private final JdbcClient jdbc;

    public ActivityJdbcRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long create(long eventId, String name, String location, OffsetDateTime start, OffsetDateTime end) {
        var keys = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO activities (event_id, activity_name, activity_location, time_start, time_end)
                VALUES (?, ?, ?, ?, ?)
                """)
                .params(eventId, name, location, start, end)
                .update(keys, "activity_id");
        return keys.getKey().longValue();
    }

    public List<Activity> findByEventId(long eventId) {
        return jdbc.sql("""
                SELECT activity_id, event_id, activity_name, activity_location, time_start, time_end
                FROM activities WHERE event_id = ? ORDER BY time_start, time_end, activity_name, activity_location
                """)
                .param(eventId)
                .query(Activity.class)
                .list();
    }

    public boolean delete(long activityId, long eventId) {
        return jdbc.sql("DELETE FROM activities WHERE activity_id = ? AND event_id = ?")
                .params(activityId, eventId)
                .update() > 0;
    }

    public boolean update(long activityId, String name, String location, OffsetDateTime start) {
        return jdbc.sql("""
                UPDATE activities
                SET activity_name = ?,
                    activity_location = ?,
                    time_start = ?,
                    time_end = ?
                WHERE activity_id = ?
                """)
                .params(name, location, start, start.plusHours(1), activityId)
                .update() > 0;
    }

    public record Activity(long activityId, long eventId, String activityName, String activityLocation,
                           OffsetDateTime timeStart, OffsetDateTime timeEnd) {}
}
