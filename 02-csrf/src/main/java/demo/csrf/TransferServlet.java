package demo.csrf;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

public class TransferServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        transfer(req, resp);
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (!"/transfer-get".equals(req.getServletPath())) {
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return;
        }
        transfer(req, resp);
    }

    private void transfer(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String from = (String) req.getSession().getAttribute("user");
        int amount;
        try {
            amount = Integer.parseInt(req.getParameter("amount"));
        } catch (NumberFormatException e) {
            Bank.record(req, "rejected: bad amount");
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "amount must be a number");
            return;
        }
        String result = Bank.transfer(from, req.getParameter("to"), amount);
        Bank.record(req, "EXECUTED transfer -> " + result);
        resp.sendRedirect("/");
    }
}
