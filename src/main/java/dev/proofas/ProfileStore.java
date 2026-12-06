package dev.proofas;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

interface ProfileStore {
    Profile get(UUID owner);
    Profile save(UUID owner, Profile profile);
}

@Repository
@ConditionalOnProperty(name = "proofas.profile-store", havingValue = "postgres", matchIfMissing = true)
class PostgresProfileStore implements ProfileStore {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    PostgresProfileStore(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Profile get(UUID owner) {
        return jdbc.sql("SELECT profile::text FROM candidate_profile WHERE owner_id = :owner")
                .param("owner", owner).query(String.class).optional()
                .map(this::decode).orElseGet(Profile::empty);
    }

    @Override
    public Profile save(UUID owner, Profile profile) {
        try {
            jdbc.sql("""
                    INSERT INTO candidate_profile(owner_id, profile)
                    VALUES (:owner, CAST(:profile AS jsonb))
                    ON CONFLICT (owner_id) DO UPDATE SET profile = EXCLUDED.profile
                    """).param("owner", owner).param("profile", json.writeValueAsString(profile)).update();
            return profile;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize profile.", exception);
        }
    }

    private Profile decode(String record) {
        try {
            return json.readValue(record, Profile.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to read stored profile.", exception);
        }
    }
}
