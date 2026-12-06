package dev.proofas;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

record Profile(
        @NotBlank @Size(max = 100) String name,
        @Size(max = 160) String education,
        @Size(max = 240) String experience,
        @Size(max = 360) String skills,
        @Size(max = 360) String interests,
        @Size(max = 300) String project,
        @NotBlank @Size(max = 140) String goal) {

    Profile {
        name = clean(name);
        education = clean(education);
        experience = clean(experience);
        skills = clean(skills);
        interests = clean(interests);
        project = clean(project);
        goal = clean(goal);
    }

    static Profile empty() {
        return new Profile("", "", "", "", "", "", "");
    }

    private static String clean(String value) {
        return value == null ? "" : value.replaceAll("\\s+", " ").strip();
    }
}
