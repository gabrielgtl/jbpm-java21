package lab;

import org.kie.api.runtime.manager.RuntimeEnvironment;
import org.kie.api.runtime.manager.RuntimeManager;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

@SpringBootConfiguration(proxyBeanMethods = false)
@EnableAutoConfiguration
public class BootLab extends Lab {
    private ConfigurableApplicationContext context;

    public static void main(String[] args) throws Exception {
        System.out.printf("Spring Boot %s, Hibernate %s%n", SpringBootVersion.getVersion(),
                org.hibernate.Version.getVersionString());
        new BootLab().run(args);
    }

    @Override
    protected RuntimeManager open(RuntimeEnvironment env) {
        context = new SpringApplicationBuilder(BootLab.class)
                .web(WebApplicationType.NONE)
                .properties("jbpm.runtime.id=lab")
                .initializers(ctx -> ((GenericApplicationContext) ctx)
                        .registerBean(RuntimeEnvironment.class, () -> env))
                .run();
        return context.getBean(RuntimeManager.class);
    }

    @Override
    protected void close(RuntimeManager manager) {
        context.close();
    }
}
