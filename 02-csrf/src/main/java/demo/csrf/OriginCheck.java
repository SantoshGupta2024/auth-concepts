package demo.csrf;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;

public final class OriginCheck {

    private OriginCheck() {
    }

    public static boolean isAllowed(HttpServletRequest req) {
        String expected = req.getScheme() + "://" + req.getHeader("Host");
        String origin = req.getHeader("Origin");
        if (origin != null) {
            return origin.equalsIgnoreCase(expected);
        }
        String referer = req.getHeader("Referer");
        if (referer != null) {
            return expected.equalsIgnoreCase(originOf(referer));
        }
        return true;
    }

    private static String originOf(String url) {
        try {
            URI uri = URI.create(url);
            String port = uri.getPort() == -1 ? "" : ":" + uri.getPort();
            return uri.getScheme() + "://" + uri.getHost() + port;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
