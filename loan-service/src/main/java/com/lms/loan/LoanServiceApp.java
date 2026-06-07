package com.lms.loan;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class LoanServiceApp {
    public static void main(String[] args) {
        SpringApplication.run(LoanServiceApp.class, args);
    }
}
