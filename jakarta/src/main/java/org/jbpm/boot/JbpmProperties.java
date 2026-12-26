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

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("jbpm")
public class JbpmProperties {

    public enum Strategy { SINGLETON, PER_PROCESS_INSTANCE, PER_REQUEST }

    /** Where to look for process definitions. */
    private List<String> processes = List.of("classpath*:processes/**/*.bpmn2", "classpath*:processes/**/*.bpmn");
    private final Runtime runtime = new Runtime();
    private final Jpa jpa = new Jpa();
    private final Transaction transaction = new Transaction();

    public List<String> getProcesses() {
        return processes;
    }

    public void setProcesses(List<String> processes) {
        this.processes = processes;
    }

    public Runtime getRuntime() {
        return runtime;
    }

    public Jpa getJpa() {
        return jpa;
    }

    public Transaction getTransaction() {
        return transaction;
    }

    public static class Runtime {
        /** Stored with every process instance. Changing it leaves the pending ones without a manager. */
        private String id = "default-singleton";
        private Strategy strategy = Strategy.SINGLETON;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public Strategy getStrategy() {
            return strategy;
        }

        public void setStrategy(Strategy strategy) {
            this.strategy = strategy;
        }
    }

    public static class Jpa {
        /** Extra properties for the jBPM persistence unit. The schema is not touched unless set here. */
        private Map<String, String> properties = new HashMap<>();

        public Map<String, String> getProperties() {
            return properties;
        }

        public void setProperties(Map<String, String> properties) {
            this.properties = properties;
        }
    }

    public static class Transaction {
        /** Narayana's log. Each running instance of the application needs its own. */
        private String logDir = "transaction-logs";
        /** Narayana's node identifier, up to 28 characters. Unique per running instance. */
        private String nodeId = "1";

        public String getLogDir() {
            return logDir;
        }

        public void setLogDir(String logDir) {
            this.logDir = logDir;
        }

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId;
        }
    }
}
