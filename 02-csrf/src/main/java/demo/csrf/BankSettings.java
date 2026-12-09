package demo.csrf;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.catalina.Context;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;

public final class BankSettings {

    private static volatile DefenceMode mode = DefenceMode.NONE;
    private static volatile boolean baselineNoneSecure;
    private static final Rfc6265CookieProcessor COOKIE_PROCESSOR = new SessionCookieProcessor();

    private BankSettings() {
    }

    static void init(Context ctx) {
        ctx.setCookieProcessor(COOKIE_PROCESSOR);
        baselineNoneSecure = "none-secure".equals(System.getProperty("baseline"));
        setMode(DefenceMode.valueOf(System.getProperty("mode", "NONE")));
    }

    public static DefenceMode getMode() {
        return mode;
    }

    public static boolean isBaselineNoneSecure() {
        return baselineNoneSecure;
    }

    public static void apply(DefenceMode newMode, boolean noneSecureBaseline) {
        baselineNoneSecure = noneSecureBaseline;
        setMode(newMode);
    }

    private static void setMode(DefenceMode newMode) {
        mode = newMode;
        COOKIE_PROCESSOR.setSameSiteCookies(sameSiteFor(newMode));
        System.out.println("Defence mode is now " + newMode + ", session cookie: " + cookieAttributesFor(newMode));
    }

    private static boolean usesBaseline(DefenceMode m) {
        return baselineNoneSecure && "unset".equals(m.getSameSite());
    }

    private static String sameSiteFor(DefenceMode m) {
        return usesBaseline(m) ? "none" : m.getSameSite();
    }

    private static boolean isSecureFor(DefenceMode m) {
        return m.isSecureCookie() || usesBaseline(m);
    }

    public static String cookieAttributesFor(DefenceMode m) {
        String sameSite = sameSiteFor(m);
        String text = "unset".equals(sameSite) ? "no SameSite attribute" : "SameSite=" + sameSite;
        return isSecureFor(m) ? text + "; Secure" : text;
    }

    private static final class SessionCookieProcessor extends Rfc6265CookieProcessor {
        @Override
        public String generateHeader(Cookie cookie, HttpServletRequest request) {
            if (isSecureFor(mode)) {
                cookie.setSecure(true);
            }
            return super.generateHeader(cookie, request);
        }
    }
}
