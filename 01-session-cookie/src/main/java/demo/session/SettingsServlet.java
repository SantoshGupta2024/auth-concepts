package demo.session;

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
        LabSettings.setHttpOnly(req.getParameter("httpOnly") != null);
        LabSettings.fixationProtection = req.getParameter("fixation") != null;
        LabSettings.setSameSite(req.getParameter("sameSite"));
        LabSettings.timeoutSeconds = Integer.parseInt(req.getParameter("timeout").trim());
        System.out.println("Settings changed: " + LabSettings.describe());
        resp.sendRedirect("/settings?saved");
    }
}
