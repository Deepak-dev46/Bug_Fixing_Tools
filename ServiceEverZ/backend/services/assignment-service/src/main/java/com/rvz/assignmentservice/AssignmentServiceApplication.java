package com.rvz.assignmentservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

// @EnableScheduling removed: AcknowledgementTimeoutScheduler was its only
// user and has been replaced by the jBPM boundary timer in
// engineer-acknowledgement.bpmn2 (see process/JbpmConfig).
@SpringBootApplication
@EnableFeignClients
public class AssignmentServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(AssignmentServiceApplication.class, args);
    }
}
