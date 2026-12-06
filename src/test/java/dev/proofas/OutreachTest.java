package dev.proofas;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.javamail.JavaMailSender;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OutreachTest {
    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final Outreach outreach = new Outreach(jdbc, mail);
    private final UUID owner = UUID.randomUUID();
    private final ApprovedMessage approved = new ApprovedMessage("Reviewed subject", "Reviewed body");

    @Test
    void sendsTheApprovedTextOnlyToTheLocalPreviewAddress() throws Exception {
        when(statement("INSERT INTO outreach").update()).thenReturn(1);
        when(statement("UPDATE outreach").update()).thenReturn(1);
        OutreachRow row = lookup("TEST_SENT");
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()));
        when(mail.createMimeMessage()).thenReturn(mime);

        assertThat(outreach.sendTest(owner, "person", approved)).isEqualTo(row);

        verify(mail).send(mime);
        assertThat(mime.getAllRecipients()).hasSize(1);
        assertThat(mime.getAllRecipients()[0].toString()).isEqualTo("preview@example.test");
        assertThat(mime.getSubject()).isEqualTo(approved.subject());
        assertThat(mime.getContent()).isEqualTo(approved.body());
        assertThat(mime.getMessageID()).matches("<[a-f0-9-]{36}@proofas\\.example\\.test>");
    }

    @Test
    void doesNotSendAgainWhenTheDatabaseClaimFails() {
        when(statement("INSERT INTO outreach").update()).thenReturn(0);
        OutreachRow row = lookup("TEST_SENT");

        assertThat(outreach.sendTest(owner, "person", approved)).isEqualTo(row);
        verify(mail, never()).createMimeMessage();
    }

    private JdbcClient.StatementSpec statement(String sql) {
        JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
        when(jdbc.sql(contains(sql))).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        return statement;
    }

    @SuppressWarnings("unchecked")
    private OutreachRow lookup(String status) {
        var statement = statement("FROM outreach o");
        JdbcClient.MappedQuerySpec<OutreachRow> result = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(any(RowMapper.class))).thenReturn(result);
        OutreachRow row = new OutreachRow("person", "Founder", "Company", approved.subject(), approved.body(),
                status, Outcome.NONE, "", UUID.randomUUID(), OffsetDateTime.now(), OffsetDateTime.now());
        when(result.optional()).thenReturn(Optional.of(row));
        return row;
    }
}
