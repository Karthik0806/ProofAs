package dev.proofas;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class MatchingTest {
    private final Matching matching = new Matching();
    private final Founder founder = new Founder("founder", "Asha Kumar", "Co-founder", "IIT Bombay",
            "Built testing tooling", "https://example.test/founder", List.of("Testing automation", "GraphQL"),
            "Build Tools", "Mumbai", "Developer tools", "testing tooling", "https://example.test/",
            "https://example.test/company", List.of("GraphQL", "Cloud"));

    @Test
    void ranksSchoolAndFounderEvidenceAboveProductAndDeduplicatesOverlaps() {
        Profile profile = new Profile("Riya", "Indian Institute of Technology Bombay", "",
                "test automation, GraphQL, GraphQL", "Cloud, GraphQL", "", "backend internships");

        Match match = matching.score(profile, founder);

        assertThat(match.score()).isEqualTo(15);
        assertThat(match.evidence()).extracting(Evidence::kind)
                .containsExactly("Shared school", "Founder skill", "Founder skill", "Startup interest");
    }

    @Test
    void ranksTiesByNameAndDraftsACompanySpecificNoteWithoutInventingOverlap() {
        Profile profile = new Profile("Riya", "Some College", "", "Java", "", "", "backend internships");
        Match match = matching.rank(profile, List.of(founder)).getFirst();
        Message message = matching.draft(profile, match);

        assertThat(match.score()).isZero();
        assertThat(message.subject()).contains("Build Tools");
        assertThat(message.body()).contains("Hi Asha", "testing tooling", "15 minutes")
                .doesNotContain("we share", "IIT Bombay", "I’ve worked with");
    }
}
