package demo.csrf;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public class SettingsServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.getRequestDispatcher("/WEB-INF/settings.jsp").forward(req, resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if ("reset".equals(req.getParameter("action"))) {
            Bank.reset();
            resp.sendRedirect("/settings?reset");
            return;
        }
        BankSettings.apply(DefenceMode.valueOf(req.getParameter("mode")), req.getParameter("baseline") != null);
        if (req.getSession(false) != null) {
            req.changeSessionId();
        }
        resp.sendRedirect("/settings?saved");
    }
}
