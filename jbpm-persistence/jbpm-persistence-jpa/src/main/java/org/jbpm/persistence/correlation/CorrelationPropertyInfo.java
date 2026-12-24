/*
 * Copyright 2017 Red Hat, Inc. and/or its affiliates.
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
package org.jbpm.persistence.correlation;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;

import org.kie.internal.process.CorrelationProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.hibernate.annotations.GenericGenerator;
import org.hibernate.annotations.Parameter;

@Entity
@Table(name = "CorrelationPropertyInfo", indexes = {@Index(name = "IDX_CorrPropInfo_Id", columnList = "correlationKey_keyId")})
public class CorrelationPropertyInfo implements CorrelationProperty<String>, Serializable {

	private static final long serialVersionUID = -4469224502447675428L;
    private static final Logger logger = LoggerFactory.getLogger(CorrelationPropertyInfo.class);

    @Transient
    private final int CORRELATION_KEY_LOG_LENGTH = Integer.parseInt(System.getProperty("org.jbpm.correlationkey.length", "255"));

    public CorrelationPropertyInfo() {
        
    }
    
    public CorrelationPropertyInfo(String name, String value) {
        this.name = name;
        if (value != null && value.length() > CORRELATION_KEY_LOG_LENGTH) {
            value = value.substring(0, CORRELATION_KEY_LOG_LENGTH);
            logger.warn("CorrelationKey content was trimmed as it was too long (more than {} characters)", CORRELATION_KEY_LOG_LENGTH);
        }
        this.value = value;
    }

    @Id
    @GeneratedValue(generator = "correlationPropertyInfoIdSeq")
    @GenericGenerator(name = "correlationPropertyInfoIdSeq", strategy = "native", parameters = {
            @Parameter(name = "sequence_name", value = "CORRELATION_PROP_ID_SEQ"),
            @Parameter(name = "increment_size", value = "1")})
    @Column(name = "propertyId")
    private long id;
    
    @Version
    @Column(name = "OPTLOCK")
    private int version;
    
    @ManyToOne
    private CorrelationKeyInfo correlationKey;
    
    private String name;
    private String value;
    
    @Override
    public String getName() {
        return this.name;
    }

    @Override
    public String getType() {        
        return String.class.getName();
    }

    @Override
    public String getValue() {
        return this.value;
    }

    public CorrelationKeyInfo getCorrelationKey() {
        return correlationKey;
    }

    public void setCorrelationKey(CorrelationKeyInfo correlationKey) {
        this.correlationKey = correlationKey;
    }

    @Override
    public String toString() {
        return "CorrelationPropertyInfo [name=" + name + ", value=" + value
                + "]";
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result
                + ((correlationKey == null) ? 0 : (int) (correlationKey.getId() ^ (correlationKey.getId() >>> 32)));
        result = prime * result + (int) (id ^ (id >>> 32));
        result = prime * result + ((name == null) ? 0 : name.hashCode());
        result = prime * result + ((value == null) ? 0 : value.hashCode());
        result = prime * result + version;
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        CorrelationPropertyInfo other = (CorrelationPropertyInfo) obj;
        if (correlationKey == null) {
            if (other.correlationKey != null)
                return false;
        } else if (correlationKey.getId() != other.correlationKey.getId())
            return false;
        if (id != other.id)
            return false;
        if (name == null) {
            if (other.name != null)
                return false;
        } else if (!name.equals(other.name))
            return false;
        if (value == null) {
            if (other.value != null)
                return false;
        } else if (!value.equals(other.value))
            return false;
        if (version != other.version)
            return false;
        return true;
    }
    

}
