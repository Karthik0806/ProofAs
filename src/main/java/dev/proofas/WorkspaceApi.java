package dev.proofas;

import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class WorkspaceApi {
    private final ProfileStore profiles;
    private final ResumeReader resumes;
    private final Directory directory;
    private final Matching matching;
    private final Outreach outreach;
    private final TestInbox inbox;

    WorkspaceApi(ProfileStore profiles, ResumeReader resumes, Directory directory,
                 Matching matching, Outreach outreach, TestInbox inbox) {
        this.profiles = profiles;
        this.resumes = resumes;
        this.directory = directory;
        this.matching = matching;
        this.outreach = outreach;
        this.inbox = inbox;
    }

    @GetMapping("/profile")
    Profile profile(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner) {
        return profiles.get(owner);
    }

    @PutMapping("/profile")
    Profile saveProfile(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner,
                        @RequestBody @Valid Profile profile) {
        return profiles.save(owner, profile);
    }

    @PostMapping("/resume")
    Profile readResume(@RequestParam("file") MultipartFile file) throws IOException {
        return resumes.read(file);
    }

    @GetMapping("/matches")
    List<Match> matches(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner) {
        return matching.rank(profiles.get(owner), directory.all());
    }

    @GetMapping("/founders/{id}/draft")
    Message generate(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner, @PathVariable String id) {
        Profile profile = profiles.get(owner);
        if (profile.name().isBlank() || profile.goal().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Save your name and outreach goal first.");
        }
        return matching.draft(profile, matching.score(profile, directory.get(id)));
    }

    @GetMapping("/outreach")
    List<OutreachRow> outreach(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner) {
        return outreach.list(owner);
    }

    @PutMapping("/outreach/{id}")
    OutreachRow saveDraft(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner, @PathVariable String id,
                          @RequestBody @Valid ApprovedMessage message) {
        directory.get(id);
        return outreach.saveDraft(owner, id, message);
    }

    @PostMapping("/outreach/{id}/send-test")
    OutreachRow sendTest(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner, @PathVariable String id,
                         @RequestBody @Valid ApprovedMessage message) {
        directory.get(id);
        return outreach.sendTest(owner, id, message);
    }

    @GetMapping("/outreach/{id}/preview")
    TestInbox.CapturedMessage preview(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner, @PathVariable String id) {
        UUID attempt = outreach.find(owner, id).map(OutreachRow::attemptId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No test attempt for this contact."));
        return inbox.find(attempt);
    }

    @PutMapping("/outreach/{id}/outcome")
    OutreachRow updateOutcome(@RequestAttribute(WorkspaceFilter.OWNER) UUID owner, @PathVariable String id,
                              @RequestBody @Valid OutcomeUpdate update) {
        return outreach.updateOutcome(owner, id, update);
    }
}

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode())
                .body(Map.of("message", error.getReason() == null ? "The request failed." : error.getReason()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    ResponseEntity<Map<String, String>> missing(NoSuchElementException error) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", error.getMessage() == null
                ? "The record could not be found." : error.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String, String>> invalid(IllegalArgumentException error) {
        return ResponseEntity.badRequest().body(Map.of("message", error.getMessage() == null
                ? "One or more inputs are invalid." : error.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> validation(MethodArgumentNotValidException error) {
        var field = error.getBindingResult().getFieldError();
        String message = field == null ? "Check the required fields."
                : "Check " + field.getField() + ": " + field.getDefaultMessage() + ".";
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> invalidBody() {
        return ResponseEntity.badRequest().body(Map.of("message", "The request body is missing or invalid."));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("message", "The résumé must be 3 MB or smaller."));
    }
}
