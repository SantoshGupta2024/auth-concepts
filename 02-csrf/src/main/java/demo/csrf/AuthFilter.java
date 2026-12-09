package demo.csrf;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.util.Set;

public class AuthFilter extends HttpFilter {

    private static final Set<String> PUBLIC_PATHS = Set.of("/login", "/settings", "/favicon.ico");

    @Override
    protected void doFilter(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws IOException, ServletException {
        if ("OPTIONS".equals(req.getMethod())) {
            Bank.record(req, "CORS preflight only - no Access-Control-Allow-* headers returned, so the browser will not send the real request");
            chain.doFilter(req, resp);
            return;
        }
        HttpSession session = req.getSession(false);
        if (PUBLIC_PATHS.contains(req.getServletPath()) || (session != null && session.getAttribute("user") != null)) {
            chain.doFilter(req, resp);
            return;
        }
        if (isStateChanging(req)) {
            Bank.record(req, "BLOCKED: no logged-in session arrived (cookie not sent? SameSite? not logged in?)");
        }
        resp.sendRedirect("/login");
    }

    private boolean isStateChanging(HttpServletRequest req) {
        return !"GET".equals(req.getMethod()) || "/transfer-get".equals(req.getServletPath());
    }
}
