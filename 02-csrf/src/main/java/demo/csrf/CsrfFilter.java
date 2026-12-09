package demo.csrf;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.util.Set;

public class CsrfFilter extends HttpFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
    private static final Set<String> EXEMPT_PATHS = Set.of("/login", "/settings");

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws IOException, ServletException {
        HttpSession session = req.getSession(false);
        if (session != null) {
            req.setAttribute("csrfToken", CsrfTokens.getOrCreate(session));
        }
        if (SAFE_METHODS.contains(req.getMethod()) || EXEMPT_PATHS.contains(req.getServletPath())) {
            chain.doFilter(req, resp);
            return;
        }
        DefenceMode mode = BankSettings.getMode();
        if (mode.isOriginCheck() && !OriginCheck.isAllowed(req)) {
            reject(req, resp, "Origin/Referer is not " + req.getScheme() + "://" + req.getHeader("Host"));
            return;
        }
        if (mode.isTokenCheck() && !CsrfTokens.isValid(req)) {
            reject(req, resp, "missing or invalid CSRF token");
            return;
        }
        chain.doFilter(req, resp);
    }

    private void reject(HttpServletRequest req, HttpServletResponse resp, String reason)
            throws ServletException, IOException {
        Bank.record(req, "BLOCKED 403 by CsrfFilter: " + reason);
        req.setAttribute("reason", reason);
        resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
        req.getRequestDispatcher("/WEB-INF/csrf-error.jsp").forward(req, resp);
    }
}
