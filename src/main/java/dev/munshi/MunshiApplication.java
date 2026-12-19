package dev.munshi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MunshiApplication {

    public static void main(String[] args) {
        SpringApplication.run(MunshiApplication.class, args);
    }
}
