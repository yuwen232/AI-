package com.shengyidazi.crm;

import io.github.cdimascio.dotenv.Dotenv;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CrmApplication {
    public static void main(String[] args) {
        Dotenv env = Dotenv.configure().directory(System.getProperty("crm.env.dir", ".")).ignoreIfMissing().load();
        env.entries().forEach(e -> {
            if (System.getenv(e.getKey()) == null && System.getProperty(e.getKey()) == null)
                System.setProperty(e.getKey(), e.getValue());
        });
        SpringApplication.run(CrmApplication.class, args);
    }
}
