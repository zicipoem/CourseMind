package com.coursemind;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * CourseMind 应用入口。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class CourseMindApplication {

    public static void main(String[] args) {
        SpringApplication.run(CourseMindApplication.class, args);
    }
}
