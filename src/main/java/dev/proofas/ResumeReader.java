package dev.proofas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class ResumeReader {
    private static final List<String> SKILLS = List.of("Java", "Spring Boot", "Python", "JavaScript",
            "TypeScript", "React", "PostgreSQL", "MongoDB", "GraphQL", "REST", "API development",
            "API testing", "Docker", "Kubernetes", "AWS", "Cloud", "DevOps", "Testing automation",
            "Fintech", "Payments", "Backend", "Developer tools", "Data infrastructure");

    private final String pdfCommand;

    ResumeReader(@Value("${proofas.pdf-command}") String pdfCommand) {
        this.pdfCommand = pdfCommand;
    }

    Profile read(MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Choose a PDF or text résumé.");
        }
        byte[] bytes = file.getBytes();
        String text;
        if (bytes.length >= 5 && new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
            text = pdfText(bytes);
        } else {
            text = new String(bytes, StandardCharsets.UTF_8);
            if (text.indexOf('\0') >= 0 || text.indexOf('\ufffd') >= 0) {
                throw new IllegalArgumentException("Use a readable PDF or a UTF-8 text file.");
            }
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException("No readable text found. Enter the facts manually or use a text PDF.");
        }
        return extract(text.substring(0, Math.min(text.length(), 32_000)));
    }

    private String pdfText(byte[] bytes) throws IOException {
        Path input = Files.createTempFile("proofas-", ".pdf");
        Path output = Files.createTempFile("proofas-", ".txt");
        try {
            Files.write(input, bytes);
            Process process;
            try {
                process = new ProcessBuilder(pdfCommand, "-f", "1", "-l", "6", "-layout", "-enc", "UTF-8",
                        input.toString(), output.toString())
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            } catch (IOException exception) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "PDF extraction is unavailable. Install Poppler or upload a text résumé.", exception);
            }
            try {
                if (!process.waitFor(6, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IllegalArgumentException("This PDF took too long to read. Try a smaller file.");
                }
            } catch (InterruptedException exception) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("PDF extraction interrupted.", exception);
            }
            if (process.exitValue() != 0) {
                throw new IllegalArgumentException("The PDF could not be read. Check whether it is encrypted or damaged.");
            }
            try (var stream = Files.newInputStream(output)) {
                return new String(stream.readNBytes(128_000), StandardCharsets.UTF_8);
            }
        } finally {
            Files.deleteIfExists(input);
            Files.deleteIfExists(output);
        }
    }

    Profile extract(String text) {
        List<String> lines = text.lines().map(String::strip).filter(line -> !line.isBlank()).toList();
        String name = field(lines, "name", 100);
        if (name.isBlank() && !lines.isEmpty() && lines.getFirst().matches("[\\p{L} .’'-]{3,70}")) {
            String first = lines.getFirst();
            if (first.contains(" ") && !first.matches("(?i).*(résumé|resume|curriculum|profile).*")) {
                name = first;
            }
        }
        String skills = field(lines, "skills|technical skills", 360);
        if (skills.isBlank()) {
            String detected = String.join(", ", SKILLS.stream().filter(skill -> Pattern.compile(
                    "(?i)(?<![a-z0-9])" + Pattern.quote(skill) + "(?![a-z0-9])").matcher(text).find()).toList());
            skills = limit(detected, 360);
        }
        return new Profile(name, field(lines, "education|school|university", 160),
                field(lines, "experience|work experience|past companies", 240), skills,
                field(lines, "interests", 360), field(lines, "project|projects", 300),
                field(lines, "goal|objective", 140));
    }

    private String field(List<String> lines, String headings, int length) {
        Pattern labeled = Pattern.compile("(?i)^(?:" + headings + ")\\s*[:–-]\\s*(.+)$");
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            var match = labeled.matcher(line);
            if (match.matches()) {
                return limit(match.group(1), length);
            }
            if (line.matches("(?i)^(?:" + headings + ")$") && index + 1 < lines.size()) {
                return limit(lines.get(index + 1), length);
            }
        }
        return "";
    }

    private String limit(String value, int max) {
        return value.substring(0, Math.min(value.length(), max)).strip();
    }
}
