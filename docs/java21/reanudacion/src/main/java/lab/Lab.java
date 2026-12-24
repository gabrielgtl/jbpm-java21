package lab;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;

import org.jbpm.process.audit.JPAAuditLogService;
import org.jbpm.process.audit.NodeInstanceLog;
import org.jbpm.process.audit.ProcessInstanceLog;
import org.jbpm.process.audit.VariableInstanceLog;
import org.jbpm.services.task.identity.JBossUserGroupCallbackImpl;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.KieSession;
import org.kie.api.runtime.manager.RuntimeEngine;
import org.kie.api.runtime.manager.RuntimeEnvironment;
import org.kie.api.runtime.manager.RuntimeEnvironmentBuilder;
import org.kie.api.runtime.manager.RuntimeManager;
import org.kie.api.runtime.manager.RuntimeManagerFactory;
import org.kie.api.runtime.process.ProcessInstance;
import org.kie.api.runtime.process.WorkflowProcessInstance;
import org.kie.api.task.TaskService;
import org.kie.api.task.model.TaskSummary;
import org.kie.internal.io.ResourceFactory;
import org.kie.internal.runtime.manager.context.EmptyContext;
import org.kie.test.util.db.DataSourceFactory;
import org.kie.test.util.db.PoolingDataSourceWrapper;

/**
 * Resume/rollback lab. Each invocation is one JVM step over the same H2 file database, or over the
 * PostgreSQL server in -Dlab.pg.port, whose schema and APP user run.sh creates beforehand.
 *
 * <pre>
 *   prepare &lt;dir&gt; &lt;label&gt;  create the schema as the admin user, create APP (row rights only), start round 1
 *   resume  &lt;dir&gt; &lt;label&gt;  as APP with hbm2ddl=none: finish the pending round, start the next one
 * </pre>
 *
 * Exits with 1 and a message on the first failed check.
 */
public class Lab {

    private static final String[] PROCESSES = {"signal", "task", "timer"};

    public static void main(String[] args) throws Exception {
        start(new Lab(), args);
    }

    /** Timer threads outlive a failed step, so end the JVM explicitly. */
    protected static void start(Lab lab, String[] args) {
        try {
            lab.run(args);
        } catch (Throwable e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    protected RuntimeManager open(RuntimeEnvironment env) {
        return RuntimeManagerFactory.Factory.get().newSingletonRuntimeManager(env, "lab");
    }

    protected void close(RuntimeManager manager) {
        manager.close();
    }

    protected void run(String[] args) throws Exception {
        String step = args[0];
        Path dir = Paths.get(args[1]).toAbsolutePath();
        String label = args[2];
        boolean prepare = "prepare".equals(step);
        Path stateFile = dir.resolve("state.properties");
        String pgPort = System.getProperty("lab.pg.port");
        String url = "jdbc:h2:file:" + dir.resolve("db") + ";AUTO_SERVER=FALSE";

        System.setProperty("jbpm.data.dir", dir.toString());
        log("step=%s label=%s java=%s", step, label, System.getProperty("java.version"));
        log("jbpm-flow=%s", jarOf(org.jbpm.process.instance.ProcessInstance.class));
        log("drools-core=%s", jarOf(org.drools.core.impl.KnowledgeBaseImpl.class));
        log("mvel=%s", jarOf(org.mvel2.MVEL.class));

        Properties state = new Properties();
        if (!prepare) {
            try (InputStream in = Files.newInputStream(stateFile)) {
                state.load(in);
            }
        }

        Properties ds = new Properties();
        ds.setProperty("className", "org.h2.jdbcx.JdbcDataSource");
        ds.setProperty("driverClassName", "org.h2.Driver");
        ds.setProperty("user", prepare ? "sa" : "APP");
        ds.setProperty("password", prepare ? "sasa" : "app");
        ds.setProperty("url", url);
        if (pgPort != null) {
            ds.setProperty("className", "org.postgresql.xa.PGXADataSource");
            ds.setProperty("driverClassName", "org.postgresql.Driver");
            ds.setProperty("user", "app");
            ds.setProperty("password", "app");
            ds.setProperty("url", "jdbc:postgresql://localhost:" + pgPort + "/lab");
            ds.setProperty("serverName", "localhost");
            ds.setProperty("portNumber", pgPort);
            ds.setProperty("databaseName", "lab");
        }
        // DataSourceFactory, not PersistenceUtil: the latter rewrites H2 URLs to its own TCP server.
        PoolingDataSourceWrapper pds = DataSourceFactory.setupPoolingDataSource("jdbc/jbpm-ds", ds);

        Map<String, Object> jpa = new HashMap<>();
        jpa.put("hibernate.hbm2ddl.auto", prepare ? "create" : "none");
        jpa.put("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
        jpa.put("hibernate.default_schema", "PUBLIC");
        if (pgPort != null) {
            jpa.put("hibernate.hbm2ddl.auto", "none");
            jpa.put("hibernate.dialect", "org.hibernate.dialect.PostgreSQL95Dialect");
            jpa.put("hibernate.default_schema", "public");
        }
        EntityManagerFactory emf = Persistence.createEntityManagerFactory("org.jbpm.persistence.jpa", jpa);

        Properties users = new Properties();
        users.setProperty("john", "users");
        RuntimeEnvironmentBuilder builder = RuntimeEnvironmentBuilder.Factory.get()
                .newDefaultBuilder()
                .entityManagerFactory(emf)
                .userGroupCallback(new JBossUserGroupCallbackImpl(users));
        for (String p : PROCESSES) {
            builder.addAsset(ResourceFactory.newClassPathResource("lab-" + p + ".bpmn2"), ResourceType.BPMN2);
        }
        RuntimeEnvironment env = builder.get();
        RuntimeManager manager = open(env);
        JPAAuditLogService audit = new JPAAuditLogService(emf);

        try {
            RuntimeEngine engine = manager.getRuntimeEngine(EmptyContext.get());
            KieSession ksession = engine.getKieSession();
            TaskService tasks = engine.getTaskService();
            log("ksession id=%d", ksession.getIdentifier());

            int round = prepare ? 0 : Integer.parseInt(state.getProperty("round"));
            if (!prepare) {
                finishRound(round, state, ksession, tasks, audit);
            }
            int next = round + 1;
            for (String p : PROCESSES) {
                String token = label + "-" + UUID.randomUUID();
                Map<String, Object> vars = Collections.singletonMap("token", token);
                ProcessInstance pi = ksession.startProcess("lab." + p, vars);
                check(pi.getState() == ProcessInstance.STATE_ACTIVE, "lab.%s did not stay active", p);
                state.setProperty(next + "." + p + ".pid", String.valueOf(pi.getId()));
                state.setProperty(next + "." + p + ".token", token);
                log("round %d: started lab.%s pid=%d token=%s", next, p, pi.getId(), token);
            }
            state.setProperty("round", String.valueOf(next));
            try (OutputStream out = Files.newOutputStream(stateFile)) {
                state.store(out, "lab state after " + label);
            }
        } finally {
            audit.dispose();
            close(manager);
            emf.close();
            pds.close();
        }

        if (pgPort != null) { // run.sh dumps the PostgreSQL schema
            log("LAB OK %s", label);
            System.exit(0);
        }
        try (Connection c = DriverManager.getConnection(url, "sa", "sasa"); Statement s = c.createStatement()) {
            if (prepare) {
                s.execute("CREATE USER APP PASSWORD 'app'");
                List<String> tables = new ArrayList<>();
                try (ResultSet rs = s.executeQuery("SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES "
                        + "WHERE TABLE_SCHEMA='PUBLIC' AND TABLE_TYPE='TABLE'")) {
                    while (rs.next()) {
                        tables.add(rs.getString(1));
                    }
                }
                for (String t : tables) {
                    s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON PUBLIC." + t + " TO APP");
                }
                log("APP user created with row rights on %d tables", tables.size());
            }
            List<String> lines = new ArrayList<>();
            try (ResultSet rs = s.executeQuery("SCRIPT NODATA NOSETTINGS")) {
                while (rs.next()) {
                    lines.add(rs.getString(1));
                }
            }
            Files.write(dir.resolve("schema-" + label + ".sql"), lines);
        }
        log("LAB OK %s", label);
        System.exit(0);
    }

    private static void finishRound(int round, Properties state, KieSession ksession, TaskService tasks,
                                    JPAAuditLogService audit) throws InterruptedException {
        // signal: read the variable from the live, unmarshalled instance, then signal twice
        long sig = pid(state, round, "signal");
        ProcessInstance pi = ksession.getProcessInstance(sig);
        check(pi != null && pi.getState() == ProcessInstance.STATE_ACTIVE, "signal pid=%d not active", sig);
        Object token = ((WorkflowProcessInstance) pi).getVariable("token");
        check(state.getProperty(round + ".signal.token").equals(token), "signal token mismatch: %s", token);
        ksession.signalEvent("go", null);
        ksession.signalEvent("go", null);
        expectCompletedOnce(audit, sig, "signal");

        // task: the human task written by the other runtime is found, started and completed by john
        long tsk = pid(state, round, "task");
        pi = ksession.getProcessInstance(tsk);
        check(pi != null && pi.getState() == ProcessInstance.STATE_ACTIVE, "task pid=%d not active", tsk);
        token = ((WorkflowProcessInstance) pi).getVariable("token");
        check(state.getProperty(round + ".task.token").equals(token), "task token mismatch: %s", token);
        List<TaskSummary> mine = new ArrayList<>();
        for (TaskSummary t : tasks.getTasksAssignedAsPotentialOwner("john", "en-UK")) {
            if (t.getProcessInstanceId() == tsk) {
                mine.add(t);
            }
        }
        check(mine.size() == 1, "expected 1 task for pid=%d, found %d", tsk, mine.size());
        TaskSummary t = mine.get(0);
        check("Review".equals(t.getName()), "task name %s", t.getName());
        tasks.start(t.getId(), "john");
        tasks.complete(t.getId(), "john", null);
        expectCompletedOnce(audit, tsk, "task");

        // timer: scheduled by the other runtime; it must fire exactly once in this JVM
        long tmr = pid(state, round, "timer");
        List<VariableInstanceLog> vars = audit.findVariableInstances(tmr, "token");
        check(!vars.isEmpty() && state.getProperty(round + ".timer.token").equals(vars.get(vars.size() - 1).getValue()),
              "timer token mismatch");
        long deadline = System.currentTimeMillis() + 90_000;
        while (status(audit, tmr) != ProcessInstance.STATE_COMPLETED && System.currentTimeMillis() < deadline) {
            Thread.sleep(500);
        }
        Thread.sleep(3000); // give a duplicate firing the chance to show up
        expectCompletedOnce(audit, tmr, "timer");
        int fired = 0;
        for (NodeInstanceLog n : audit.findNodeInstances(tmr, "timer")) {
            if (n.getType() == NodeInstanceLog.TYPE_EXIT) {
                fired++;
            }
        }
        check(fired == 1, "timer pid=%d fired %d times", tmr, fired);
        log("round %d: signal, task and timer finished once each", round);
    }

    private static void expectCompletedOnce(JPAAuditLogService audit, long pid, String what) {
        check(status(audit, pid) == ProcessInstance.STATE_COMPLETED, "%s pid=%d not completed", what, pid);
        int ends = 0;
        for (NodeInstanceLog n : audit.findNodeInstances(pid, "end")) {
            if (n.getType() == NodeInstanceLog.TYPE_ENTER) {
                ends++;
            }
        }
        check(ends == 1, "%s pid=%d reached end %d times", what, pid, ends);
        log("%s pid=%d completed once", what, pid);
    }

    private static int status(JPAAuditLogService audit, long pid) {
        ProcessInstanceLog l = audit.findProcessInstance(pid);
        return l == null ? -1 : l.getStatus();
    }

    private static long pid(Properties state, int round, String p) {
        return Long.parseLong(state.getProperty(round + "." + p + ".pid"));
    }

    private static String jarOf(Class<?> c) {
        String loc = c.getProtectionDomain().getCodeSource().getLocation().getPath();
        return loc.substring(loc.lastIndexOf('/') + 1);
    }

    private static void check(boolean ok, String fmt, Object... args) {
        if (!ok) {
            log("CHECK FAILED: " + fmt, args);
            System.exit(1);
        }
    }

    private static void log(String fmt, Object... args) {
        System.out.println("[lab] " + String.format(fmt, args));
    }
}
