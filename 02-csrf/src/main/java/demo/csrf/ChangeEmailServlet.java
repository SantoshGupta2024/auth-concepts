package demo.csrf;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public class ChangeEmailServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String user = (String) req.getSession().getAttribute("user");
        String email = req.getParameter("email");
        if (email == null || email.isBlank()) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "email is required");
            return;
        }
        Bank.EMAILS.put(user, email.trim());
        Bank.record(req, "EXECUTED change-email -> " + user + " now has " + email.trim());
        resp.sendRedirect("/");
    }
}
