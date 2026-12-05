package app.relentless;

import app.relentless.auth.CheckAccountCommand;
import app.relentless.auth.MintInviteCommand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class RelentlessApplication {

    public static void main(String[] args) {
        if (MintInviteCommand.isRequested(args) || CheckAccountCommand.isRequested(args)) {
            System.exit(SpringApplication.exit(commandLine().run(args)));
        }
        SpringApplication.run(RelentlessApplication.class, args);
    }

    /** For one-off commands: no web server, and the app exits once the command has run. */
    static SpringApplication commandLine() {
        SpringApplication application = new SpringApplication(RelentlessApplication.class);
        application.setWebApplicationType(WebApplicationType.NONE);
        application.setAdditionalProfiles(MintInviteCommand.PROFILE);
        return application;
    }
}
