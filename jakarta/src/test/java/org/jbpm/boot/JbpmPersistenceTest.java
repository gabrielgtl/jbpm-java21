package org.jbpm.boot;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Id;
import jakarta.persistence.PersistenceContext;

import org.jbpm.process.audit.AuditLogService;
import org.jbpm.services.task.identity.JBossUserGroupCallbackImpl;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.kie.api.runtime.manager.RuntimeManager;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.api.task.TaskService;
import org.kie.api.task.UserGroupCallback;
import org.kie.api.task.model.TaskSummary;
import org.kie.internal.runtime.manager.context.ProcessInstanceIdContext;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** Runs on H2, or on any other database given with -Dspring.datasource.url, username and password. */
public class JbpmPersistenceTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @SpringBootConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class Application {
        @Bean
        UserGroupCallback users() {
            Properties users = new Properties();
            users.setProperty("john", "users");
            return new JBossUserGroupCallbackImpl(users);
        }

        @Bean
        Orders orders(RuntimeManager manager) {
            return new Orders(manager);
        }
    }

    @Entity(name = "PurchaseOrder")
    public static class PurchaseOrder {
        @Id
        public String id;
    }

    /** What an application does: its own data and the process in one transaction. */
    public static class Orders {
        @PersistenceContext
        EntityManager em;
        private final RuntimeManager manager;

        Orders(RuntimeManager manager) {
            this.manager = manager;
        }

        @Transactional
        public long place(String id, String process, boolean fail) {
            PurchaseOrder order = new PurchaseOrder();
            order.id = id;
            em.persist(order);
            var engine = manager.getRuntimeEngine(ProcessInstanceIdContext.get());
            long pid = engine.getKieSession().startProcess(process, Map.of("order", id)).getId();
            manager.disposeRuntimeEngine(engine);
            if (fail) {
                throw new IllegalStateException("rolled back by the test, pid=" + pid);
            }
            return pid;
        }

        @Transactional
        public PurchaseOrder find(String id) {
            return em.find(PurchaseOrder.class, id);
        }
    }

    private ConfigurableApplicationContext start(String ddl, String strategy) {
        Path db = folder.getRoot().toPath().resolve("db");
        return new SpringApplicationBuilder(Application.class).web(WebApplicationType.NONE).properties(
                "spring.datasource.url=jdbc:h2:file:" + db + ";NON_KEYWORDS=VALUE",
                "spring.datasource.username=sa",
                "spring.jpa.hibernate.ddl-auto=" + ddl,
                "jbpm.runtime.id=orders",
                "jbpm.runtime.strategy=" + strategy,
                "jbpm.transaction.log-dir=" + folder.getRoot().toPath().resolve("tx"),
                "jbpm.jpa.properties[hibernate.hbm2ddl.auto]=" + ddl).run();
    }

    private static List<TaskSummary> tasks(ConfigurableApplicationContext context) {
        return context.getBean(TaskService.class).getTasksAssignedAsPotentialOwner("john", "en-UK");
    }

    private static int status(ConfigurableApplicationContext context, long pid) {
        return context.getBean(AuditLogService.class).findProcessInstance(pid).getStatus();
    }

    private static void complete(ConfigurableApplicationContext context, long pid) {
        List<TaskSummary> tasks = tasks(context);
        assertEquals(1, tasks.size());
        assertEquals(Long.valueOf(pid), tasks.get(0).getProcessInstanceId());
        TaskService service = context.getBean(TaskService.class);
        service.start(tasks.get(0).getId(), "john");
        service.complete(tasks.get(0).getId(), "john", Map.of());
        assertEquals(ProcessInstance.STATE_COMPLETED, status(context, pid));
    }

    @Test
    public void commitsAndRollsBackTheProcessWithTheApplicationData() {
        try (var context = start("create", "singleton")) {
            Orders orders = context.getBean(Orders.class);

            assertThrows(IllegalStateException.class, () -> orders.place("bad", "boot.task", true));
            assertNull(orders.find("bad"));
            assertTrue(tasks(context).isEmpty());
            assertTrue(context.getBean(AuditLogService.class).findProcessInstances().isEmpty());

            long pid = orders.place("good", "boot.task", false);
            assertEquals("good", orders.find("good").id);
            assertEquals(ProcessInstance.STATE_ACTIVE, status(context, pid));
            complete(context, pid);
        }
    }

    @Test
    public void resumesAPendingTaskAfterARestart() {
        long pid;
        try (var context = start("create", "singleton")) {
            pid = context.getBean(Orders.class).place("pending", "boot.task", false);
        }
        try (var context = start("none", "singleton")) {
            complete(context, pid);
        }
    }

    @Test
    public void runsOneSessionPerProcessInstance() {
        try (var context = start("create", "per-process-instance")) {
            assertEquals("PerProcessInstanceRuntimeManager",
                         context.getBean(RuntimeManager.class).getClass().getSimpleName());
            complete(context, context.getBean(Orders.class).place("own-session", "boot.task", false));
        }
    }

    @Test
    public void firesTimersOutsideTheCallersTransaction() throws Exception {
        try (var context = start("create", "singleton")) {
            long pid = context.getBean(Orders.class).place("timer", "boot.timer", false);
            for (int i = 0; i < 100 && status(context, pid) != ProcessInstance.STATE_COMPLETED; i++) {
                Thread.sleep(100);
            }
            assertEquals(ProcessInstance.STATE_COMPLETED, status(context, pid));
        }
    }
}
