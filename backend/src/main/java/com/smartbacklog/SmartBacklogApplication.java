package com.smartbacklog;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SmartBacklogApplication {

    public static void main(String[] args) {
        boolean cli = isCli(args);
        // One jar, two front doors: the CLI runs without a web server so it never binds port 8080.
        var context = new SpringApplicationBuilder(SmartBacklogApplication.class)
                .web(cli ? WebApplicationType.NONE : WebApplicationType.SERVLET)
                .profiles(cli ? "cli" : "web")
                .run(args);
        if (cli) {
            System.exit(SpringApplication.exit(context));
        }
    }

    static boolean isCli(String[] args) {
        return Arrays.stream(args)
                .anyMatch(arg -> arg.startsWith("--input")
                        || arg.startsWith("--eval")
                        || arg.equals("--spring.profiles.active=cli"));
    }
}
