/*
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jbpm.boot;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import io.agroal.springframework.boot.AgroalDataSourceAutoConfiguration;
import jakarta.persistence.EntityManagerFactory;
import org.jbpm.process.audit.AuditLogService;
import org.jbpm.process.audit.JPAAuditLogService;
import org.jbpm.services.task.HumanTaskServiceFactory;
import org.kie.api.io.ResourceType;
import org.kie.api.runtime.manager.RegisterableItemsFactory;
import org.kie.api.runtime.manager.RuntimeEnvironment;
import org.kie.api.runtime.manager.RuntimeEnvironmentBuilder;
import org.kie.api.runtime.manager.RuntimeManager;
import org.kie.api.runtime.manager.RuntimeManagerFactory;
import org.kie.api.task.TaskService;
import org.kie.api.task.UserGroupCallback;
import org.kie.internal.io.ResourceFactory;
import org.kie.internal.task.api.UserInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.orm.jpa.hibernate.SpringJtaPlatform;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.jta.JtaTransactionManager;

/**
 * The engine on top of the application's data source and JTA transactions. Every bean can be replaced. An
 * application that only declares a {@link RuntimeEnvironment} gets just the {@link RuntimeManager}.
 */
@AutoConfiguration(after = {JbpmTransactionAutoConfiguration.class, AgroalDataSourceAutoConfiguration.class,
        DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
@EnableConfigurationProperties(JbpmProperties.class)
public class JbpmAutoConfiguration {

    static final String EMF = "jbpmEntityManagerFactory";

    // Agroal expects the connection back before the transaction ends.
    private static final String HANDLING_MODE = "hibernate.connection.handling_mode";
    private static final String RELEASE_BEFORE_COMPLETION = "DELAYED_ACQUISITION_AND_RELEASE_BEFORE_TRANSACTION_COMPLETION";

    private static final Logger logger = LoggerFactory.getLogger(JbpmAutoConfiguration.class);

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnMissingBean(RuntimeEnvironment.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    @ConditionalOnBean({JtaTransactionManager.class, UserGroupCallback.class})
    static class Persistence {

        // Not a default candidate, so the application keeps its own auto-configured persistence unit.
        @Bean(name = EMF, defaultCandidate = false)
        @ConditionalOnMissingBean(name = EMF)
        LocalContainerEntityManagerFactoryBean jbpmEntityManagerFactory(DataSource dataSource, JtaTransactionManager jta,
                                                                        JbpmProperties properties) {
            Map<String, Object> jpa = new LinkedHashMap<>();
            jpa.put("hibernate.transaction.jta.platform", new SpringJtaPlatform(jta));
            jpa.put(HANDLING_MODE, RELEASE_BEFORE_COMPLETION);
            jpa.putAll(properties.getJpa().getProperties());

            LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
            factory.setPersistenceXmlLocation("classpath:META-INF/jbpm-persistence.xml");
            factory.setJtaDataSource(dataSource);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(jpa);
            return factory;
        }

        /** The same for the application's own persistence unit. */
        @Bean
        HibernatePropertiesCustomizer jbpmConnectionHandling() {
            return jpa -> jpa.putIfAbsent(HANDLING_MODE, RELEASE_BEFORE_COMPLETION);
        }

        @Bean
        @ConditionalOnMissingBean
        TaskService jbpmTaskService(@Qualifier(EMF) EntityManagerFactory emf, UserGroupCallback users,
                                    ObjectProvider<UserInfo> userInfo) {
            var configurator = HumanTaskServiceFactory.newTaskServiceConfigurator()
                    .entityManagerFactory(emf).userGroupCallback(users);
            userInfo.ifAvailable(configurator::userInfo);
            return configurator.getTaskService();
        }

        @Bean(destroyMethod = "dispose")
        @ConditionalOnMissingBean
        AuditLogService jbpmAuditLogService(@Qualifier(EMF) EntityManagerFactory emf) {
            return new JPAAuditLogService(emf);
        }

        @Bean
        RuntimeEnvironment jbpmRuntimeEnvironment(@Qualifier(EMF) EntityManagerFactory emf, TaskService tasks,
                                                  UserGroupCallback users, ObjectProvider<UserInfo> userInfo,
                                                  ObjectProvider<RegisterableItemsFactory> items,
                                                  JbpmProperties properties, ResourcePatternResolver resolver)
                throws IOException {
            RuntimeEnvironmentBuilder builder = RuntimeEnvironmentBuilder.Factory.get().newDefaultBuilder()
                    .entityManagerFactory(emf)
                    .userGroupCallback(users)
                    .addEnvironmentEntry("org.kie.api.task.TaskService", tasks);
            userInfo.ifAvailable(builder::userInfo);
            items.ifAvailable(builder::registerableItemsFactory);

            // By URL, so overlapping patterns do not add a definition twice.
            Map<String, Resource> definitions = new LinkedHashMap<>();
            for (String pattern : properties.getProcesses()) {
                for (Resource resource : resolver.getResources(pattern)) {
                    definitions.put(resource.getURL().toString(), resource);
                }
            }
            if (definitions.isEmpty()) {
                logger.warn("No process definitions found in {}", properties.getProcesses());
            }
            for (Resource definition : definitions.values()) {
                logger.info("Adding process definition {}", definition);
                builder.addAsset(ResourceFactory.newByteArrayResource(definition.getContentAsByteArray())
                        .setSourcePath(definition.getFilename()), ResourceType.BPMN2);
            }
            return builder.get();
        }
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnSingleCandidate(RuntimeEnvironment.class)
    @ConditionalOnMissingBean(RuntimeManager.class)
    public RuntimeManager jbpmRuntimeManager(RuntimeEnvironment environment, JbpmProperties properties) {
        RuntimeManagerFactory factory = RuntimeManagerFactory.Factory.get();
        String id = properties.getRuntime().getId();
        return switch (properties.getRuntime().getStrategy()) {
            case SINGLETON -> factory.newSingletonRuntimeManager(environment, id);
            case PER_PROCESS_INSTANCE -> factory.newPerProcessInstanceRuntimeManager(environment, id);
            case PER_REQUEST -> factory.newPerRequestRuntimeManager(environment, id);
        };
    }
}
