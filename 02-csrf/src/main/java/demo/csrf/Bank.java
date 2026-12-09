package demo.csrf;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Bank {

    public static final Map<String, Integer> BALANCES = new LinkedHashMap<>();
    public static final Map<String, String> EMAILS = new LinkedHashMap<>();
    private static final List<String[]> EVENTS = new ArrayList<>();

    static {
        reset();
    }

    private Bank() {
    }

    public static synchronized void reset() {
        BALANCES.put("alice", 1000);
        BALANCES.put("bob", 500);
        BALANCES.put("mallory", 0);
        EMAILS.put("alice", "alice@bank.example");
        EMAILS.put("bob", "bob@bank.example");
        EMAILS.put("mallory", "mallory@evil.example");
        EVENTS.clear();
    }

    public static synchronized String transfer(String from, String to, int amount) {
        if (!BALANCES.containsKey(to)) {
            return "unknown recipient " + to;
        }
        if (amount <= 0 || BALANCES.get(from) < amount) {
            return "invalid amount " + amount;
        }
        BALANCES.put(from, BALANCES.get(from) - amount);
        BALANCES.put(to, BALANCES.get(to) + amount);
        return "OK: moved " + amount + " from " + from + " to " + to;
    }

    public static synchronized void record(HttpServletRequest req, String outcome) {
        HttpSession session = req.getSession(false);
        Object user = session == null ? null : session.getAttribute("user");
        String query = req.getQueryString() == null ? "" : "?" + req.getQueryString();
        String[] event = {
                LocalTime.now().withNano(0).toString(),
                BankSettings.getMode().name(),
                req.getMethod() + " " + req.getRequestURI() + query,
                String.valueOf(req.getHeader("Origin")),
                String.valueOf(req.getHeader("Referer")),
                req.getRequestedSessionId() == null ? "NO" : "yes" + (user == null ? " (no valid login)" : " (" + user + ")"),
                outcome
        };
        EVENTS.add(0, event);
        if (EVENTS.size() > 25) {
            EVENTS.remove(EVENTS.size() - 1);
        }
        System.out.println("[bank] " + String.join(" | ", event));
    }

    public static synchronized List<String[]> events() {
        return new ArrayList<>(EVENTS);
    }
}
