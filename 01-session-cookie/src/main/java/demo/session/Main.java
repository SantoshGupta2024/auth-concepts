package demo.session;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;

import java.io.File;

public class Main {

    public static void main(String[] args) throws Exception {
        int port = Integer.getInteger("port", 8081);
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(new File("target/tomcat").getAbsolutePath());
        tomcat.setPort(port);
        tomcat.getConnector();

        Context ctx = tomcat.addWebapp("", new File("src/main/webapp").getAbsolutePath());
        ctx.setParentClassLoader(Main.class.getClassLoader());
        LabSettings.init(ctx);

        addServlet(ctx, "login", new LoginServlet(), "/login");
        addServlet(ctx, "logout", new LogoutServlet(), "/logout");
        addServlet(ctx, "cart", new CartServlet(), "/cart");
        addServlet(ctx, "settings", new SettingsServlet(), "/settings");
        addServlet(ctx, "lab", new CookieLabServlet(), "/lab", "/lab/echo");
        addServlet(ctx, "evil", new EvilServlet(), "/evil/*");
        addFilter(ctx, "auth", new AuthFilter(), "/account.jsp");

        tomcat.start();
        System.out.println("Session/cookie lab running at http://localhost:" + port + "  (Ctrl+C to stop)");
        System.out.println("Settings: " + LabSettings.describe());
        tomcat.getServer().await();
    }

    private static void addServlet(Context ctx, String name, HttpServlet servlet, String... patterns) {
        Tomcat.addServlet(ctx, name, servlet);
        for (String p : patterns) {
            ctx.addServletMappingDecoded(p, name);
        }
    }

    private static void addFilter(Context ctx, String name, Filter filter, String pattern) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        ctx.addFilterDef(def);
        FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPattern(pattern);
        ctx.addFilterMap(map);
    }
}
