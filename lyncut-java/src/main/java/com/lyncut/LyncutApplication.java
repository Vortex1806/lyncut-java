package com.lyncut;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class LyncutApplication {

    public static void main(String[] args) {
        SpringApplication.run(LyncutApplication.class, args);
    }
}
