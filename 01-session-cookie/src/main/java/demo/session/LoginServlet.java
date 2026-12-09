package demo.session;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.util.Map;

public class LoginServlet extends HttpServlet {

    private static final Map<String, String> USERS = Map.of("alice", "password", "bob", "password");

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.getRequestDispatcher("/WEB-INF/login.jsp").forward(req, resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String username = req.getParameter("username");
        String password = req.getParameter("password");
        if (username == null || !USERS.containsKey(username) || !USERS.get(username).equals(password)) {
            req.setAttribute("error", "Invalid username or password");
            doGet(req, resp);
            return;
        }
        String idBefore = req.getSession().getId();
        if (LabSettings.fixationProtection) {
            req.changeSessionId();
        }
        HttpSession session = req.getSession();
        session.setMaxInactiveInterval(LabSettings.timeoutSeconds);
        session.setAttribute("user", username);
        session.setAttribute("idBeforeLogin", idBefore);
        resp.sendRedirect("/account.jsp");
    }
}
