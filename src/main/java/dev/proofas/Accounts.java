package dev.proofas;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class Accounts {
    static final String ACCOUNT = "proofas.account";
    private final JdbcClient jdbc;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String missingAccountHash = passwords.encode(UUID.randomUUID().toString());

    Accounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/session")
    SessionAccount session(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null && session.getAttribute(ACCOUNT) instanceof SessionAccount account) {
            return account;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to open your workspace.");
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    SessionAccount signup(@RequestBody @Valid Credentials input, HttpServletRequest request) {
        String email = input.email().strip().toLowerCase(Locale.ROOT);
        if (input.password().length() < 12 || input.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use at least 12 characters and at most 72 UTF-8 bytes.");
        }
        UUID id = UUID.randomUUID();
        int created = jdbc.sql("""
                INSERT INTO account (id, email, password_hash) VALUES (:id, :email, :hash)
                ON CONFLICT (email) DO NOTHING
                """).param("id", id).param("email", email)
                .param("hash", passwords.encode(input.password())).update();
        if (created == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email already has an account.");
        }
        return openSession(request, new SessionAccount(id, email));
    }

    @PostMapping("/login")
    SessionAccount login(@RequestBody @Valid Credentials input, HttpServletRequest request) {
        String email = input.email().strip().toLowerCase(Locale.ROOT);
        var found = jdbc.sql("SELECT id, password_hash FROM account WHERE email = :email")
                .param("email", email).query((rs, index) -> new AccountCredentials(
                        rs.getObject("id", UUID.class), rs.getString("password_hash"))).optional();
        String hash = found.map(AccountCredentials::hash).orElse(missingAccountHash);
        if (input.password().getBytes(StandardCharsets.UTF_8).length > 72
                || !passwords.matches(input.password(), hash) || found.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "The email or password is incorrect.");
        }
        return openSession(request, new SessionAccount(found.orElseThrow().id(), email));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private SessionAccount openSession(HttpServletRequest request, SessionAccount account) {
        var previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        request.getSession().setAttribute(ACCOUNT, account);
        return account;
    }

    private record AccountCredentials(UUID id, String hash) {}
}

record SessionAccount(UUID id, String email) {}

record Credentials(@NotBlank @Email @Size(max = 254) String email,
                   @NotBlank @Size(max = 72) String password) {}
