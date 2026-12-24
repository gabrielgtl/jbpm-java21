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

package org.jbpm.casemgmt.impl.audit;

import java.io.Serializable;
import java.util.Date;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.Transient;

import org.jbpm.casemgmt.api.audit.CaseFileData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.hibernate.annotations.GenericGenerator;
import org.hibernate.annotations.Parameter;

@Entity
@Table(indexes = { 
        @Index(name = "IDX_CaseFileDataLog_caseId", columnList="caseId"),
        @Index(name = "IDX_CaseFileDataLog_itemName", columnList="itemName")
})
public class CaseFileDataLog implements Serializable, CaseFileData {

    private static final Logger logger = LoggerFactory.getLogger(CaseFileDataLog.class);
    private static final long serialVersionUID = 7667968668409641210L;
    
    @Transient
    private final int VARIABLE_LOG_LENGTH = Integer.parseInt(System.getProperty("org.jbpm.cases.var.log.length", "255"));

    @Id
    @GeneratedValue(generator = "caseFileDataLogIdSeq")
    @GenericGenerator(name = "caseFileDataLogIdSeq", strategy = "native", parameters = {
            @Parameter(name = "sequence_name", value = "CASE_FILE_DATA_LOG_ID_SEQ"),
            @Parameter(name = "increment_size", value = "1")})
    private long id;

    private String caseId;
    
    private String caseDefId;
    
    private String itemName;
    
    private String itemValue;
    
    private String itemType;
    
    @Temporal(jakarta.persistence.TemporalType.TIMESTAMP)
    private Date lastModified;
    
    private String lastModifiedBy;

    public CaseFileDataLog() {
        
    }
    
    public CaseFileDataLog(String caseId, String caseDefId, String itemName) {
        this.caseId = caseId;
        this.caseDefId = caseDefId;
        this.itemName = itemName;
    }

    public long getId() {
        return id;
    }
    
    public void setId(long id) {
        this.id = id;
    }
    
    @Override
    public String getCaseId() {
        return caseId;
    }
    
    public void setCaseId(String caseId) {
        this.caseId = caseId;
    }
    
    @Override
    public String getCaseDefId() {
        return caseDefId;
    }
        
    public void setCaseDefId(String caseDefId) {
        this.caseDefId = caseDefId;
    }
    
    @Override
    public String getItemName() {
        return itemName;
    }
        
    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    @Override
    public String getItemValue() {
        return itemValue;
    }
    
    public void setItemValue(String itemValue) {
        if (itemValue != null && itemValue.length() > VARIABLE_LOG_LENGTH) {
            itemValue = itemValue.substring(0, VARIABLE_LOG_LENGTH);
            logger.warn("Variable content was trimmed as it was too long (more than {} characters)", VARIABLE_LOG_LENGTH);
        }
        this.itemValue = itemValue;
    }
    
    @Override
    public String getItemType() {
        return itemType;
    }
    
    public void setItemType(String itemType) {
        this.itemType = itemType;
    }
    
    @Override
    public Date getLastModified() {
        return lastModified;
    }
    
    public void setLastModified(Date lastModified) {
        this.lastModified = lastModified;
    }
    
    @Override
    public String getLastModifiedBy() {
        return lastModifiedBy;
    }
    
    public void setLastModifiedBy(String lastModifiedBy) {
        this.lastModifiedBy = lastModifiedBy;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((caseDefId == null) ? 0 : caseDefId.hashCode());
        result = prime * result + ((caseId == null) ? 0 : caseId.hashCode());
        result = prime * result + (int) (id ^ (id >>> 32));
        result = prime * result + ((itemName == null) ? 0 : itemName.hashCode());
        result = prime * result + ((itemType == null) ? 0 : itemType.hashCode());
        result = prime * result + ((itemValue == null) ? 0 : itemValue.hashCode());
        result = prime * result + ((lastModified == null) ? 0 : lastModified.hashCode());
        result = prime * result + ((lastModifiedBy == null) ? 0 : lastModifiedBy.hashCode());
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
        CaseFileDataLog other = (CaseFileDataLog) obj;
        if (caseDefId == null) {
            if (other.caseDefId != null)
                return false;
        } else if (!caseDefId.equals(other.caseDefId))
            return false;
        if (caseId == null) {
            if (other.caseId != null)
                return false;
        } else if (!caseId.equals(other.caseId))
            return false;
        if (id != other.id)
            return false;
        if (itemName == null) {
            if (other.itemName != null)
                return false;
        } else if (!itemName.equals(other.itemName))
            return false;
        if (itemType == null) {
            if (other.itemType != null)
                return false;
        } else if (!itemType.equals(other.itemType))
            return false;
        if (itemValue == null) {
            if (other.itemValue != null)
                return false;
        } else if (!itemValue.equals(other.itemValue))
            return false;
        if (lastModified == null) {
            if (other.lastModified != null)
                return false;
        } else if (!lastModified.equals(other.lastModified))
            return false;
        if (lastModifiedBy == null) {
            if (other.lastModifiedBy != null)
                return false;
        } else if (!lastModifiedBy.equals(other.lastModifiedBy))
            return false;
        return true;
    }

    @Override
    public String toString() {
        return "CaseFileDataLog [id=" + id + ", caseId=" + caseId + ", caseDefId=" + caseDefId + ", itemName=" + itemName + ", itemValue=" + itemValue + ", itemType=" + itemType + ", lastModified=" + lastModified + ", lastModifiedBy=" + lastModifiedBy + "]";
    }
}
