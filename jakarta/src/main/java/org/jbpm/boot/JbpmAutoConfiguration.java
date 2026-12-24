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

import org.kie.api.runtime.manager.RuntimeEnvironment;
import org.kie.api.runtime.manager.RuntimeManager;
import org.kie.api.runtime.manager.RuntimeManagerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.annotation.Bean;

/** The application owns the persistence unit, transaction manager and process definitions. */
@AutoConfiguration
public class JbpmAutoConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnSingleCandidate(RuntimeEnvironment.class)
    @ConditionalOnMissingBean(RuntimeManager.class)
    public RuntimeManager jbpmRuntimeManager(RuntimeEnvironment environment,
                                             @Value("${jbpm.runtime.id:default-singleton}") String id) {
        return RuntimeManagerFactory.Factory.get().newSingletonRuntimeManager(environment, id);
    }
}
