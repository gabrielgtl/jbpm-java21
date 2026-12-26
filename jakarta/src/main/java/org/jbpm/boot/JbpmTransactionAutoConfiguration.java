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

import com.arjuna.ats.arjuna.common.CoreEnvironmentBean;
import com.arjuna.ats.arjuna.common.CoreEnvironmentBeanException;
import com.arjuna.ats.arjuna.common.ObjectStoreEnvironmentBean;
import com.arjuna.ats.internal.jta.transaction.arjunacore.TransactionSynchronizationRegistryImple;
import com.arjuna.common.internal.util.propertyservice.BeanPopulator;
import io.agroal.springframework.boot.AgroalDataSourceAutoConfiguration;
import org.drools.persistence.api.TransactionManagerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.jta.JtaTransactionManager;

/** Narayana as the transaction manager of Spring and of the engine. Backs off if the application has its own. */
@AutoConfiguration(before = {AgroalDataSourceAutoConfiguration.class, DataSourceAutoConfiguration.class,
        TransactionAutoConfiguration.class})
@ConditionalOnMissingBean(TransactionManager.class)
@EnableConfigurationProperties(JbpmProperties.class)
public class JbpmTransactionAutoConfiguration {

    private static final String FACTORY = "org.kie.txm.factory.class";

    @Bean
    JtaTransactionManager transactionManager(JbpmProperties properties) throws CoreEnvironmentBeanException {
        // Narayana reads these when it creates the first transaction of the JVM.
        BeanPopulator.getDefaultInstance(CoreEnvironmentBean.class)
                .setNodeIdentifier(properties.getTransaction().getNodeId());
        for (String store : new String[] {null, "communicationStore", "stateStore"}) {
            BeanPopulator.getNamedInstance(ObjectStoreEnvironmentBean.class, store)
                    .setObjectStoreDir(properties.getTransaction().getLogDir());
        }
        if (System.getProperty(FACTORY) == null) {
            System.setProperty(FACTORY, NarayanaTransactionManagerFactory.class.getName());
            TransactionManagerFactory.resetInstance();
        }
        JtaTransactionManager manager = new JtaTransactionManager(com.arjuna.ats.jta.UserTransaction.userTransaction(),
                com.arjuna.ats.jta.TransactionManager.transactionManager());
        manager.setTransactionSynchronizationRegistry(new TransactionSynchronizationRegistryImple());
        return manager;
    }
}
