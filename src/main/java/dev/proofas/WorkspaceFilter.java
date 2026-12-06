package dev.proofas;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class WorkspaceFilter extends OncePerRequestFilter {
    static final String OWNER = "proofasOwner";
    private static final Set<String> AUTH_PATHS = Set.of(
            "/api/auth/session", "/api/auth/signup", "/api/auth/login", "/api/auth/logout");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("Content-Security-Policy",
                "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'self'");
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (path.startsWith("/api/")) {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())
                    && !"1".equals(request.getHeader("X-ProofAs-Request"))) {
                reject(response, 403, "Open ProofAs to make this change.");
                return;
            }
            if (!AUTH_PATHS.contains(path)) {
                var session = request.getSession(false);
                if (session == null || !(session.getAttribute(Accounts.ACCOUNT) instanceof SessionAccount account)) {
                    reject(response, 401, "Sign in to open your workspace.");
                    return;
                }
                request.setAttribute(OWNER, account.id());
            }
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
