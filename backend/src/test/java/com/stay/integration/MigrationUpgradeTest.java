package com.stay.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** An existing database (schema V5 with real-looking data) upgrades non-destructively to the latest schema. */
class MigrationUpgradeTest {

    @Test
    void upgradesExistingDataWithoutLosingSwipesOrStayIds() {
        var pg = SharedPostgres.INSTANCE;
        var admin = JdbcClient.create(new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword()));
        String db = "upgrade_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        admin.sql("CREATE DATABASE " + db).update();
        String url = pg.getJdbcUrl().replaceFirst("/[^/?]+(\\?|$)", "/" + db + "$1");
        var ds = new DriverManagerDataSource(url, pg.getUsername(), pg.getPassword());

        // 1. database as it exists today (up to V5, including the seed data)
        Flyway.configure().dataSource(ds).locations("classpath:db/migration").target("5").load().migrate();
        var jdbc = JdbcClient.create(ds);
        UUID user = UUID.randomUUID();
        UUID trip = UUID.randomUUID();
        UUID seeded = jdbc.sql("SELECT id FROM stays ORDER BY name LIMIT 1").query(UUID.class).single();
        int seedCount = jdbc.sql("SELECT count(*) FROM stays").query(Integer.class).single();
        jdbc.sql("INSERT INTO users (id, email, password_hash, display_name) VALUES (:u, 'old@x.y', 'h', 'Old')").param("u", user).update();
        jdbc.sql("INSERT INTO trips (id, created_by_user_id, invite_code, location_name, start_date, end_date) VALUES (:t, :u, 'abc123', 'Paris', :s, :e)")
                .param("t", trip).param("u", user).param("s", LocalDate.now()).param("e", LocalDate.now().plusDays(3)).update();
        jdbc.sql("INSERT INTO swipes (id, trip_id, user_id, stay_id, liked) VALUES (gen_random_uuid(), :t, :u, :s, true)")
                .param("t", trip).param("u", user).param("s", seeded).update();
        // an existing match (two likes on another seeded stay) must be recorded, not re-announced later
        UUID friend = UUID.randomUUID();
        UUID matched = jdbc.sql("SELECT id FROM stays ORDER BY name OFFSET 1 LIMIT 1").query(UUID.class).single();
        jdbc.sql("INSERT INTO users (id, email, password_hash, display_name) VALUES (:u, 'friend@x.y', 'h', 'Friend')").param("u", friend).update();
        for (UUID u : new UUID[] { user, friend }) {
            jdbc.sql("INSERT INTO swipes (id, trip_id, user_id, stay_id, liked) VALUES (gen_random_uuid(), :t, :u, :s, true)")
                    .param("t", trip).param("u", u).param("s", matched).update();
        }

        // 2. upgrade to the latest schema
        var result = Flyway.configure().dataSource(ds).locations("classpath:db/migration").load().migrate();
        assertThat(result.success).isTrue();

        // 3. nothing lost; seeds are identified as MOCK with their own UUID as external id
        assertThat(jdbc.sql("SELECT count(*) FROM stays").query(Integer.class).single()).isEqualTo(seedCount);
        assertThat(jdbc.sql("SELECT count(*) FROM swipes WHERE stay_id = :s AND liked").param("s", seeded).query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT source FROM stays WHERE id = :s").param("s", seeded).query(String.class).single()).isEqualTo("MOCK");
        assertThat(jdbc.sql("SELECT external_id FROM stays WHERE id = :s").param("s", seeded).query(String.class).single()).isEqualTo(seeded.toString());
        assertThat(jdbc.sql("SELECT count(*) FROM stays WHERE source <> 'MOCK'").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM trip_candidates").query(Integer.class).single()).isZero();
        // V7: pre-existing matches are backfilled (one like is not a match)
        assertThat(jdbc.sql("SELECT stay_id FROM trip_matches WHERE trip_id = :t").param("t", trip).query(UUID.class).list())
                .containsExactly(matched);

        // 4. identity is unique per (source, external_id), and the source namespace is closed
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO stays (id, name, location_name, source, external_id) VALUES (gen_random_uuid(), 'dup', 'x', 'MOCK', :e)")
                .param("e", seeded.toString()).update()).hasMessageContaining("uq_stays_source_external");
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO stays (id, name, location_name, source, external_id) VALUES (gen_random_uuid(), 'x', 'x', 'OTHER', 'e1')")
                .update()).hasMessageContaining("chk_stays_source");
        // same external id in another namespace is a different property
        jdbc.sql("INSERT INTO stays (id, name, location_name, source, external_id) VALUES (gen_random_uuid(), 'x', 'x', 'LITEAPI_SANDBOX', :e)")
                .param("e", seeded.toString()).update();

        admin.sql("DROP DATABASE " + db + " WITH (FORCE)").update();
    }
}
