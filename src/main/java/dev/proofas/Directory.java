package dev.proofas;

import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class Directory {
    private static final String QUERY = """
            SELECT f.id, f.name, f.role, f.education, f.experience, f.source_url AS founder_source,
                   f.tags AS founder_tags, s.name AS startup_name, s.india_base, s.sector,
                   s.focus, s.website, s.source_url AS startup_source, s.tags AS startup_tags
            FROM founder f JOIN startup s ON s.id = f.startup_id
            """;

    private final JdbcClient jdbc;

    Directory(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Founder> all() {
        return rows(jdbc.sql(QUERY + " ORDER BY f.name")).list();
    }

    Founder get(String id) {
        return rows(jdbc.sql(QUERY + " WHERE f.id = :id").param("id", id)).optional()
                .orElseThrow(() -> new NoSuchElementException("Founder not found."));
    }

    private JdbcClient.MappedQuerySpec<Founder> rows(JdbcClient.StatementSpec statement) {
        return statement.query((rs, row) -> new Founder(
                rs.getString("id"), rs.getString("name"), rs.getString("role"),
                rs.getString("education"), rs.getString("experience"), rs.getString("founder_source"),
                Arrays.asList((String[]) rs.getArray("founder_tags").getArray()),
                rs.getString("startup_name"), rs.getString("india_base"), rs.getString("sector"),
                rs.getString("focus"), rs.getString("website"), rs.getString("startup_source"),
                Arrays.asList((String[]) rs.getArray("startup_tags").getArray())));
    }
}

record Founder(String id, String name, String role, String education, String experience,
               String founderSource, List<String> founderTags, String startupName,
               String indiaBase, String sector, String focus, String website,
               String startupSource, List<String> startupTags) {}
