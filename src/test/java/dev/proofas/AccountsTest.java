package dev.proofas;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountsTest {
    private final JdbcClient database = mock(JdbcClient.class);
    private final Accounts accounts = new Accounts(database);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final Credentials credentials = new Credentials("Demo@example.test", "proofas-demo-password");

    @Test
    void signupHashesThePasswordAndStartsAFreshSession() {
        var statement = statement("INSERT INTO account");
        when(statement.update()).thenReturn(1);
        var old = request.getSession();
        var account = accounts.signup(credentials, request);

        assertThat(account.email()).isEqualTo("demo@example.test");
        assertThat(request.getSession()).isNotSameAs(old);
        assertThat(accounts.session(request)).isEqualTo(account);
        var stored = ArgumentCaptor.forClass(String.class);
        verify(statement).param(eq("hash"), stored.capture());
        assertThat(stored.getValue()).isNotEqualTo(credentials.password());
        assertThat(new BCryptPasswordEncoder().matches(credentials.password(), stored.getValue())).isTrue();
        accounts.logout(request);
        assertThatThrownBy(() -> accounts.session(request)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("401");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void unknownLoginDoesNotCreateASession() {
        var statement = statement("SELECT id, password_hash");
        JdbcClient.MappedQuerySpec mapped = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(any(RowMapper.class))).thenReturn(mapped);
        when(mapped.optional()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accounts.login(credentials, request)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("401");
        assertThat(request.getSession(false)).isNull();
    }

    private JdbcClient.StatementSpec statement(String sql) {
        var statement = mock(JdbcClient.StatementSpec.class);
        when(database.sql(contains(sql))).thenReturn(statement);
        when(statement.param(anyString(), any())).thenReturn(statement);
        return statement;
    }
}
