package demo.session;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public class CookieLabServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        req.getRequestDispatcher("/WEB-INF/lab.jsp").forward(req, resp);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Cookie cookie = new Cookie(req.getParameter("name"), req.getParameter("value"));
        cookie.setPath(req.getParameter("path"));
        cookie.setHttpOnly(req.getParameter("httpOnly") != null);
        cookie.setSecure(req.getParameter("secure") != null);
        String sameSite = req.getParameter("sameSite");
        if (sameSite != null && !sameSite.isEmpty()) {
            cookie.setAttribute("SameSite", sameSite);
        }
        String maxAge = req.getParameter("maxAge");
        if (maxAge != null && !maxAge.isBlank()) {
            cookie.setMaxAge(Integer.parseInt(maxAge.trim()));
        }
        resp.addCookie(cookie);
        resp.sendRedirect("/lab");
    }
}
