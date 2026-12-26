package org.jbpm.boot;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import org.jbpm.runtime.manager.impl.SimpleRegisterableItemsFactory;
import org.jbpm.services.task.identity.JBossUserGroupCallbackImpl;
import org.junit.Test;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.manager.RuntimeEnvironment;
import org.kie.api.runtime.manager.RuntimeEnvironmentBuilder;
import org.kie.api.runtime.manager.RuntimeManager;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.internal.io.ResourceFactory;
import org.kie.internal.runtime.manager.context.EmptyContext;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The engine in memory. Without a database, the application excludes the data source. */
public class JbpmAutoConfigurationTest {

    private static final String NO_DATABASE = "spring.autoconfigure.exclude="
            + "io.agroal.springframework.boot.AgroalDataSourceAutoConfiguration,"
            + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration";

    @SpringBootConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {
    }

    static class Processes {
        @Bean
        RuntimeEnvironment processes() {
            String bpmn = """
                    <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" targetNamespace="urn:test"
                                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                                 xsi:schemaLocation="http://www.omg.org/spec/BPMN/20100524/MODEL BPMN20.xsd">
                      <process id="hello" name="Hello" isExecutable="true">
                        <startEvent id="start"/>
                        <sequenceFlow id="flow" sourceRef="start" targetRef="end"/>
                        <endEvent id="end"/>
                      </process>
                    </definitions>
                    """;
            return RuntimeEnvironmentBuilder.Factory.get().newDefaultInMemoryBuilder()
                    .registerableItemsFactory(new SimpleRegisterableItemsFactory())
                    .userGroupCallback(new JBossUserGroupCallbackImpl(new Properties()))
                    .addAsset(ResourceFactory.newByteArrayResource(bpmn.getBytes(StandardCharsets.UTF_8))
                            .setSourcePath("hello.bpmn2"), ResourceType.BPMN2)
                    .get();
        }
    }

    @Test
    public void createsNoManagerWithoutAnEnvironment() {
        try (var context = new SpringApplicationBuilder(Application.class)
                .web(WebApplicationType.NONE).properties(NO_DATABASE).run()) {
            assertTrue(context.getBeansOfType(RuntimeManager.class).isEmpty());
        }
    }

    @Test
    public void runsProcessWithTheStarterAlone() {
        try (var context = new SpringApplicationBuilder(Application.class, Processes.class)
                .web(WebApplicationType.NONE).properties(NO_DATABASE, "jbpm.runtime.id=smoke").run()) {
            RuntimeManager manager = context.getBean(RuntimeManager.class);
            assertEquals("smoke", manager.getIdentifier());
            var engine = manager.getRuntimeEngine(EmptyContext.get());
            try {
                assertEquals(ProcessInstance.STATE_COMPLETED, engine.getKieSession().startProcess("hello").getState());
            } finally {
                manager.disposeRuntimeEngine(engine);
            }
        }
    }
}
