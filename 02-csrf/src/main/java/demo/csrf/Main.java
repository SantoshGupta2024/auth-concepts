package demo.csrf;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;
import org.apache.catalina.Context;
import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;

import java.io.File;

public class Main {

    public static void main(String[] args) throws Exception {
        Tomcat bank = createBank(Integer.getInteger("bank.port", 8082));
        Tomcat attacker = createAttacker(Integer.getInteger("attacker.port", 8092));
        bank.start();
        attacker.start();
        System.out.println("Bank     : http://localhost:8082     (log in as alice/password)");
        System.out.println("Attacker : http://127.0.0.1:8092     (cross-site: different host name)");
        System.out.println("Attacker : http://localhost:8092     (same-site: only the port differs)");
        System.out.println("Defence mode: " + BankSettings.getMode() + "   (Ctrl+C to stop)");
        bank.getServer().await();
    }

    private static Tomcat createBank(int port) {
        Tomcat tomcat = newTomcat(port, "bank");
        Context ctx = tomcat.addWebapp("", new File("src/main/webapp").getAbsolutePath());
        ctx.setParentClassLoader(Main.class.getClassLoader());
        BankSettings.init(ctx);

        addServlet(ctx, "login", new LoginServlet(), "/login");
        addServlet(ctx, "logout", new LogoutServlet(), "/logout");
        addServlet(ctx, "transfer", new TransferServlet(), "/transfer", "/transfer-get");
        addServlet(ctx, "email", new ChangeEmailServlet(), "/change-email");
        addServlet(ctx, "settings", new SettingsServlet(), "/settings");
        addFilter(ctx, "auth", new AuthFilter());
        addFilter(ctx, "csrf", new CsrfFilter());
        return tomcat;
    }

    private static Tomcat createAttacker(int port) {
        Tomcat tomcat = newTomcat(port, "attacker");
        tomcat.addWebapp("", new File("src/main/attacker").getAbsolutePath());
        return tomcat;
    }

    private static Tomcat newTomcat(int port, String name) {
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(new File("target/tomcat-" + name).getAbsolutePath());
        tomcat.setPort(port);
        tomcat.getConnector();
        return tomcat;
    }

    private static void addServlet(Context ctx, String name, HttpServlet servlet, String... patterns) {
        Tomcat.addServlet(ctx, name, servlet);
        for (String p : patterns) {
            ctx.addServletMappingDecoded(p, name);
        }
    }

    private static void addFilter(Context ctx, String name, Filter filter) {
        FilterDef def = new FilterDef();
        def.setFilterName(name);
        def.setFilter(filter);
        ctx.addFilterDef(def);
        FilterMap map = new FilterMap();
        map.setFilterName(name);
        map.addURLPattern("/*");
        ctx.addFilterMap(map);
    }
}
