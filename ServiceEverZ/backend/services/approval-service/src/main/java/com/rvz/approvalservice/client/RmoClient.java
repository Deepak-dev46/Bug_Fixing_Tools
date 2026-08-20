package com.rvz.approvalservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.Map;

@FeignClient(name = "rmo-service", url = "${rmo.service.url:http://api-gateway:8080}")
public interface RmoClient {

    @GetMapping("/api/v1/rmo/projects/{projectId}")
    Map<String, Object> getProjectById(@PathVariable("projectId") Long projectId);

    @GetMapping("/api/v1/rmo/users/{userId}")
    Map<String, Object> getUserById(@PathVariable("userId") String userId);
}
