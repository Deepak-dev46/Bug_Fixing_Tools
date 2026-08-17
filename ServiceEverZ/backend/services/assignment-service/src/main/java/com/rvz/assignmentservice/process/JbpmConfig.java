package com.rvz.assignmentservice.process;

import org.kie.api.KieServices;
import org.kie.api.builder.KieBuilder;
import org.kie.api.builder.KieFileSystem;
import org.kie.api.builder.Message;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.KieContainer;
import org.kie.api.runtime.KieSession;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import com.rvz.assignmentservice.process.handler.EngineerAcknowledgementTaskHandler;
import com.rvz.assignmentservice.process.handler.ReassignEngineerWorkItemHandler;

/**
 * Builds the embedded jBPM process engine (a {@link KieSession}) from the
 * BPMN2 process definition(s) under src/main/resources/processes, mirroring
 * the existing {@code DroolsConfig} pattern used for the .drl rule files.
 *
 * jBPM is used ONLY as the workflow/timer engine: it waits for the
 * engineer's acknowledgement and manages the boundary timer/reassignment
 * loop. All decision logic (who to assign, how long to wait) still comes
 * from the existing Drools {@code KieContainer} / {@code
 * AssignmentDecisionService} - nothing rule-related is duplicated or moved
 * into jBPM.
 *
 * The KieSession is kept as a Spring singleton so long-running process
 * instances (and their pending boundary timers) stay alive for the life of
 * the application, the same way the old {@code AcknowledgementTimeoutScheduler}
 * relied on the app staying up between its 5-minute polls.
 *
 * NOTE on durability: this configuration does not wire up jBPM's optional
 * JPA persistence/audit unit, so in-flight process instances live in
 * memory, not in a jBPM-specific table. That is a deliberate scope
 * decision to keep the integration minimal: the {@code ticket_assignments}
 * table (status / assignedAt / processInstanceId / workItemId) remains the
 * durable source of truth throughout, and the pre-existing
 * POST /api/assignments/{ticketId}/check-timeout endpoint still works as a
 * manual fallback. For HA/multi-node production deployments, add
 * jbpm-persistence-jpa and back the RuntimeManager with the application's
 * datasource so timers survive restarts and are visible from any node.
 */
@Configuration
public class JbpmConfig {

    private static final String PROCESS_PATH = "processes/";

    @Bean
    public KieSession processKieSession(EngineerAcknowledgementTaskHandler ackHandler,
                                         ReassignEngineerWorkItemHandler reassignHandler) throws Exception {
        KieServices kieServices = KieServices.Factory.get();
        KieFileSystem kieFileSystem = kieServices.newKieFileSystem();

        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] processFiles = resolver.getResources("classpath*:" + PROCESS_PATH + "**/*.bpmn2");

        if (processFiles.length == 0) {
            throw new IllegalStateException(
                    "No BPMN2 process files found under classpath:" + PROCESS_PATH
                            + " - the engineer-acknowledgement workflow cannot be loaded.");
        }

        for (Resource process : processFiles) {
            String path = "src/main/resources/" + PROCESS_PATH + process.getFilename();
            kieFileSystem.write(path, kieServices.getResources()
                    .newInputStreamResource(process.getInputStream())
                    .setResourceType(ResourceType.BPMN2));
        }

        KieBuilder kieBuilder = kieServices.newKieBuilder(kieFileSystem);
        kieBuilder.buildAll();

        if (kieBuilder.getResults().hasMessages(Message.Level.ERROR)) {
            throw new IllegalStateException(
                    "jBPM process compilation failed: " + kieBuilder.getResults().getMessages());
        }

        KieContainer kieContainer = kieServices.newKieContainer(kieServices.getRepository().getDefaultReleaseId());
        KieSession kieSession = kieContainer.newKieSession();

        kieSession.getWorkItemManager().registerWorkItemHandler(
                ProcessConstants.ACKNOWLEDGEMENT_TASK, ackHandler);
        kieSession.getWorkItemManager().registerWorkItemHandler(
                ProcessConstants.REASSIGN_TASK, reassignHandler);

        return kieSession;
    }
}
