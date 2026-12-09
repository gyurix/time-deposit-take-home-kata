package org.ikigaidigital;

import org.ikigaidigital.config.DatabaseStartupWait;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class TimeDepositApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(TimeDepositApplication.class);
        application.addListeners(new DatabaseStartupWait());
        try {
            application.run(args);
        } catch (DatabaseStartupWait.Cancelled _) {
            Thread.currentThread().interrupt();
        }
    }
}
