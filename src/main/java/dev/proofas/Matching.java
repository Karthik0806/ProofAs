package dev.proofas;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

@Service
class Matching {
    List<Match> rank(Profile profile, List<Founder> people) {
        return people.stream().map(person -> score(profile, person))
                .sorted(Comparator.comparingInt(Match::score).reversed()
                        .thenComparing(match -> match.founder().name())
                        .thenComparing(match -> match.founder().id()))
                .toList();
    }

    Match score(Profile profile, Founder person) {
        List<Evidence> evidence = new ArrayList<>();
        if (!person.education().isBlank()
                && normalize(person.education()).equals(normalize(profile.education()))) {
            evidence.add(new Evidence("Shared school", person.education(), 6));
        }

        Set<String> skills = terms(profile.skills());
        Set<String> interests = terms(profile.interests());
        Set<String> counted = new LinkedHashSet<>();
        addTopics(evidence, person.founderTags(), skills, interests, counted, "Founder", 4, 3);
        addTopics(evidence, person.startupTags(), skills, interests, counted, "Startup", 2, 1);
        evidence.sort(Comparator.comparingInt(Evidence::points).reversed());
        return new Match(person, evidence.stream().mapToInt(Evidence::points).sum(), List.copyOf(evidence));
    }

    Message draft(Profile profile, Match match) {
        Founder person = match.founder();
        String firstName = person.name().split(" ", 2)[0];
        String intro = "I’m " + profile.name() + ".";
        String connection = match.evidence().stream().findFirst()
                .map(item -> switch (item.kind()) {
                    case "Shared school" -> "I noticed we share a connection to " + item.value() + ".";
                    case "Founder skill" -> "I’ve worked with " + item.value()
                            + " and was interested to see it in your work.";
                    case "Founder interest" -> "I’m interested in " + item.value()
                            + " and noticed it’s part of your work.";
                    case "Startup skill" -> "My experience with " + item.value()
                            + " is what drew me to " + person.startupName() + ".";
                    default -> "My interest in " + item.value()
                            + " is what drew me to " + person.startupName() + ".";
                })
                .orElse("I came across " + person.startupName() + " while researching teams in India.");
        String previousWork = profile.project().isBlank() ? profile.experience() : profile.project();
        String work = previousWork.isBlank() ? "" : " " + sentence(previousWork);
        String body = """
                Hi %s,

                %s %s%s

                I’m exploring %s and would like to learn more about %s. Would you have 15 minutes for a quick chat?

                Thanks,
                %s
                """.formatted(firstName, intro, connection, work, profile.goal().replaceFirst("[.!?]+$", ""),
                person.focus(), profile.name()).strip();
        return new Message("A quick question about " + person.startupName(), body);
    }

    private void addTopics(List<Evidence> evidence, List<String> topics, Set<String> skills,
                           Set<String> interests, Set<String> counted, String origin,
                           int skillPoints, int interestPoints) {
        for (String topic : topics) {
            String key = normalize(topic);
            if (counted.contains(key)) {
                continue;
            }
            if (skills.contains(key)) {
                evidence.add(new Evidence(origin + " skill", topic, skillPoints));
                counted.add(key);
            } else if (interests.contains(key)) {
                evidence.add(new Evidence(origin + " interest", topic, interestPoints));
                counted.add(key);
            }
        }
    }

    private Set<String> terms(String input) {
        return new LinkedHashSet<>(Stream.of(input.split("[,;]")).map(Matching::normalize)
                .filter(value -> !value.isBlank()).toList());
    }

    private static String normalize(String input) {
        String value = input.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
        return switch (value) {
            case "postgres", "psql" -> "postgresql";
            case "api", "apis", "web apis" -> "api development";
            case "backend engineering", "backend development" -> "backend";
            case "test automation", "automated testing" -> "testing automation";
            case "bits pilani", "birla institute of technology and science pilani" -> "bits pilani";
            case "iit bombay", "indian institute of technology bombay" -> "iit bombay";
            default -> value;
        };
    }

    private String sentence(String text) {
        return text.matches(".*[.!?]$") ? text : text + ".";
    }
}

record Match(Founder founder, int score, List<Evidence> evidence) {}
record Evidence(String kind, String value, int points) {}
record Message(String subject, String body) {}
