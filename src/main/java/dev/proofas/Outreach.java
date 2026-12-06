package dev.proofas;

import jakarta.mail.MessagingException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class Outreach {
    private static final Logger LOG = LoggerFactory.getLogger(Outreach.class);
    private static final String SELECT = """
            SELECT o.*, f.name AS founder_name, s.name AS startup_name
            FROM outreach o JOIN founder f ON f.id = o.founder_id
            JOIN startup s ON s.id = f.startup_id
            WHERE o.owner_id = :owner
            """;

    private final JdbcClient jdbc;
    private final JavaMailSender mail;

    Outreach(JdbcClient jdbc, JavaMailSender mail) {
        this.jdbc = jdbc;
        this.mail = mail;
    }

    List<OutreachRow> list(UUID owner) {
        return query(jdbc.sql(SELECT + " ORDER BY o.updated_at DESC, o.founder_id").param("owner", owner)).list();
    }

    Optional<OutreachRow> find(UUID owner, String founderId) {
        return query(jdbc.sql(SELECT + " AND o.founder_id = :founder")
                .param("owner", owner).param("founder", founderId)).optional();
    }

    OutreachRow saveDraft(UUID owner, String founder, ApprovedMessage message) {
        int changed = jdbc.sql("""
                INSERT INTO outreach(owner_id, founder_id, subject, body)
                VALUES (:owner, :founder, :subject, :body)
                ON CONFLICT (owner_id, founder_id) DO UPDATE
                    SET subject = EXCLUDED.subject, body = EXCLUDED.body, updated_at = now()
                WHERE outreach.delivery_status = 'DRAFT'
                """).param("owner", owner).param("founder", founder)
                .param("subject", message.subject().strip()).param("body", message.body().strip()).update();
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This message has already entered the test inbox flow.");
        }
        return find(owner, founder).orElseThrow();
    }

    OutreachRow sendTest(UUID owner, String founder, ApprovedMessage approved) {
        UUID attempt = UUID.randomUUID();
        String subject = approved.subject().strip();
        String body = approved.body().strip();
        int claimed = jdbc.sql("""
                INSERT INTO outreach(owner_id, founder_id, subject, body, delivery_status, attempt_id)
                VALUES (:owner, :founder, :subject, :body, 'SENDING', :attempt)
                ON CONFLICT (owner_id, founder_id) DO UPDATE
                    SET subject = EXCLUDED.subject, body = EXCLUDED.body,
                        delivery_status = 'SENDING', attempt_id = EXCLUDED.attempt_id, updated_at = now()
                WHERE outreach.delivery_status = 'DRAFT'
                """).param("owner", owner).param("founder", founder).param("subject", subject)
                .param("body", body).param("attempt", attempt).update();
        if (claimed == 0) {
            return find(owner, founder).orElseThrow();
        }

        String status = "TEST_SENT";
        try {
            var mime = mail.createMimeMessage();
            var message = new MimeMessageHelper(mime, "UTF-8");
            message.setFrom("proofas@example.test");
            message.setTo(TestInbox.RECIPIENT);
            message.setSubject(subject);
            message.setText(body, false);
            mime.setHeader("Message-ID", "<" + TestInbox.messageId(attempt) + ">");
            mail.send(mime);
        } catch (MailException | MessagingException exception) {
            // SMTP can accept a message before a connection fails. Leave the attempt available for inspection.
            status = "CHECK_INBOX";
            LOG.warn("Test delivery attempt {} needs review ({})", attempt, exception.getClass().getSimpleName());
        }

        jdbc.sql("""
                UPDATE outreach SET delivery_status = :status, updated_at = now(),
                    sent_at = CASE WHEN :status = 'TEST_SENT' THEN now() ELSE NULL END
                WHERE owner_id = :owner AND founder_id = :founder AND attempt_id = :attempt
                """).param("status", status).param("owner", owner).param("founder", founder)
                .param("attempt", attempt).update();
        return find(owner, founder).orElseThrow();
    }

    OutreachRow updateOutcome(UUID owner, String founder, OutcomeUpdate update) {
        int changed = jdbc.sql("""
                UPDATE outreach SET outcome = :outcome, note = :note, updated_at = now()
                WHERE owner_id = :owner AND founder_id = :founder
                  AND delivery_status IN ('TEST_SENT', 'CHECK_INBOX')
                """).param("owner", owner).param("founder", founder)
                .param("outcome", update.outcome().name()).param("note", update.note().strip()).update();
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Send a test message before logging an outcome.");
        }
        return find(owner, founder).orElseThrow();
    }

    private JdbcClient.MappedQuerySpec<OutreachRow> query(JdbcClient.StatementSpec statement) {
        return statement.query((rs, index) -> new OutreachRow(
                rs.getString("founder_id"), rs.getString("founder_name"), rs.getString("startup_name"),
                rs.getString("subject"), rs.getString("body"), rs.getString("delivery_status"),
                Outcome.valueOf(rs.getString("outcome")), rs.getString("note"),
                rs.getObject("attempt_id", UUID.class), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getObject("sent_at", OffsetDateTime.class)));
    }
}

record ApprovedMessage(
        @NotBlank @Size(max = 160) @Pattern(regexp = "[^\\p{Cntrl}]+") String subject,
        @NotBlank @Size(max = 4000) String body) {}

enum Outcome { NONE, REPLIED, CALL_BOOKED, CLOSED }

record OutcomeUpdate(@NotNull Outcome outcome, @Size(max = 1200) String note) {
    OutcomeUpdate {
        note = note == null ? "" : note;
    }
}

record OutreachRow(String founderId, String founderName, String startupName, String subject,
                   String body, String deliveryStatus, Outcome outcome, String note,
                   UUID attemptId, OffsetDateTime updatedAt, OffsetDateTime sentAt) {}
