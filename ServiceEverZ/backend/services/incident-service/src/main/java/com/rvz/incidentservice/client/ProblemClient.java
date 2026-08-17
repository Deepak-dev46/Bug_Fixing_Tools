package com.rvz.incidentservice.client;

import com.rvz.incidentservice.dto.problem.CreateProblemRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * Feign client for problem-service.
 *
 * Used by {@link com.rvz.incidentservice.workflow.IncidentWorkflowEngine}
 * to implement the escalation gateway that used to be a jBPM exclusive
 * gateway: "escalate an incident into a Problem record if it's recurring
 * or high-impact". Routed through the API Gateway exactly like every other
 * inter-service call in this project (POST /api/problems is already
 * exposed there — no gateway change required).
 */
@FeignClient(name = "problem-service", url = "${problem.service.url}")
public interface ProblemClient {

    @PostMapping("/api/problems")
    Map<String, Object> createProblem(@RequestBody CreateProblemRequest request);
}
