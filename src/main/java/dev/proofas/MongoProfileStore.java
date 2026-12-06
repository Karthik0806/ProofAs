package dev.proofas;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.ReplaceOptions;
import jakarta.annotation.PreDestroy;
import java.util.Objects;
import java.util.UUID;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;
import static com.mongodb.client.model.Filters.eq;

@Repository
@ConditionalOnProperty(name = "proofas.profile-store", havingValue = "mongo")
class MongoProfileStore implements ProfileStore {
    private final MongoClient client;
    private final MongoCollection<Document> profiles;
    private final ObjectMapper json;

    MongoProfileStore(@Value("${proofas.mongo-uri}") String uri, ObjectMapper json) {
        ConnectionString connection = new ConnectionString(uri);
        String database = Objects.requireNonNull(connection.getDatabase(), "Set a MongoDB database in the URI.");
        client = MongoClients.create(connection);
        profiles = client.getDatabase(database).getCollection("candidate_profiles");
        this.json = json;
    }

    @Override
    public Profile get(UUID owner) {
        Document row = profiles.find(eq("_id", owner.toString())).first();
        if (row == null) {
            return Profile.empty();
        }
        try {
            return json.readValue(row.get("profile", Document.class).toJson(), Profile.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to read stored profile.", exception);
        }
    }

    @Override
    public Profile save(UUID owner, Profile profile) {
        try {
            String id = owner.toString();
            Document record = new Document("_id", id)
                    .append("profile", Document.parse(json.writeValueAsString(profile)));
            profiles.replaceOne(eq("_id", id), record, new ReplaceOptions().upsert(true));
            return profile;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize profile.", exception);
        }
    }

    @PreDestroy
    void close() {
        client.close();
    }
}
