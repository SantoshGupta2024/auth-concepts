package demo.session;

import org.apache.catalina.Context;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;

public final class LabSettings {

    public static volatile boolean fixationProtection = true;
    public static volatile int timeoutSeconds = 300;
    public static volatile boolean secure;

    private static Context context;
    private static Rfc6265CookieProcessor cookieProcessor;

    private LabSettings() {
    }

    static void init(Context ctx) {
        context = ctx;
        cookieProcessor = new Rfc6265CookieProcessor();
        ctx.setCookieProcessor(cookieProcessor);
        setHttpOnly(Boolean.parseBoolean(System.getProperty("httponly", "true")));
        setSameSite(System.getProperty("samesite", "Lax"));
        fixationProtection = Boolean.parseBoolean(System.getProperty("fixation", "true"));
        timeoutSeconds = Integer.getInteger("timeout", 300);
        secure = Boolean.getBoolean("secure");
        ctx.addServletContainerInitializer((classes, sc) -> sc.getSessionCookieConfig().setSecure(secure), null);
    }

    public static boolean isHttpOnly() {
        return context.getUseHttpOnly();
    }

    public static void setHttpOnly(boolean on) {
        context.setUseHttpOnly(on);
    }

    public static String getSameSite() {
        return cookieProcessor.getSameSiteCookies().getValue();
    }

    public static void setSameSite(String value) {
        cookieProcessor.setSameSiteCookies(value);
    }

    public static String describe() {
        return "HttpOnly=" + isHttpOnly() + ", SameSite=" + getSameSite() + ", Secure=" + secure
                + ", fixationProtection=" + fixationProtection + ", timeoutSeconds=" + timeoutSeconds;
    }
}
