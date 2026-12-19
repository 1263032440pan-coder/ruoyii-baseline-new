package com.szh;

import com.szh.web.config.RequiredConfigEnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

/**
 * 启动程序
 *
 * @author admin
 */
@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class})
public class Application {
    public static void main(String[] args) {
        RequiredConfigEnvironmentPostProcessor.checkSourceResourcesBeforeRun(args);
        ConfigurableApplicationContext context = SpringApplication.run(Application.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  若依启动成功   ლ(´ڡ`ლ)ﾞ  \n" +
                " .-------.       ____     __        \n" +
                " |  _ _   \\      \\   \\   /  /    \n" +
                " | ( ' )  |       \\  _. /  '       \n" +
                " |(_ o _) /        _( )_ .'         \n" +
                " | (_,_).' __  ___(_ o _)'          \n" +
                " |  |\\ \\  |  ||   |(_,_)'         \n" +
                " |  | \\ `'   /|   `-'  /           \n" +
                " |  |  \\    /  \\      /           \n" +
                " ''-'   `'-'    `-..-'              ");
        System.out.println("Swagger/Knife4j address: " + getSwaggerUrl(context));
    }

    private static String getSwaggerUrl(ConfigurableApplicationContext context) {
        Environment env = context.getEnvironment();
        int port = context instanceof ServletWebServerApplicationContext webContext
                ? webContext.getWebServer().getPort()
                : env.getProperty("server.port", Integer.class, 8080);
        String contextPath = env.getProperty("server.servlet.context-path", "");
        if (contextPath == null || contextPath.isBlank() || "/".equals(contextPath)) {
            contextPath = "";
        } else if (!contextPath.startsWith("/")) {
            contextPath = "/" + contextPath;
        }
        return "http://localhost:" + port + contextPath + "/doc.html  |  dev token: "
                + "http://localhost:" + port + contextPath;
    }
}
