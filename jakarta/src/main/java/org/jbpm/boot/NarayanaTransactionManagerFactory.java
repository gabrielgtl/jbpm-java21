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

import com.arjuna.ats.internal.jta.transaction.arjunacore.TransactionSynchronizationRegistryImple;
import org.drools.persistence.api.TransactionManager;
import org.drools.persistence.api.TransactionManagerFactory;
import org.drools.persistence.jta.JtaTransactionManager;
import org.kie.api.runtime.Environment;

/** Gives the engine the same Narayana transactions Spring uses. The default factory looks them up in JNDI. */
public class NarayanaTransactionManagerFactory extends TransactionManagerFactory {

    @Override
    public TransactionManager newTransactionManager() {
        return new JtaTransactionManager(com.arjuna.ats.jta.UserTransaction.userTransaction(),
                                         new TransactionSynchronizationRegistryImple(),
                                         com.arjuna.ats.jta.TransactionManager.transactionManager());
    }

    @Override
    public TransactionManager newTransactionManager(Environment environment) {
        return newTransactionManager();
    }
}
