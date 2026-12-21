package com.costasruben.ovellanegra;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class OvellaNegraApplication {

    public static void main(String[] args) {
        SpringApplication.run(OvellaNegraApplication.class, args);
    }

}
