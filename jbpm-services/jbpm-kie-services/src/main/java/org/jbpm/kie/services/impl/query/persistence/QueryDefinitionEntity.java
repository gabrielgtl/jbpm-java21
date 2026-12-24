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

package org.jbpm.kie.services.impl.query.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.jbpm.kie.services.impl.query.SqlQueryDefinition;
import org.jbpm.services.api.query.model.QueryDefinition;
import org.jbpm.services.api.query.model.QueryDefinition.Target;
import org.hibernate.annotations.GenericGenerator;
import org.hibernate.annotations.Parameter;

/*
 * Named queries defined in services orm file
 */
@Entity
@Table(name="QueryDefinitionStore", uniqueConstraints={@UniqueConstraint(columnNames="qName")})
public class QueryDefinitionEntity {
    
    @Id
    @GeneratedValue(generator = "queryDefIdSeq")
    @GenericGenerator(name = "queryDefIdSeq", strategy = "native", parameters = {
            @Parameter(name = "sequence_name", value = "QUERY_DEF_ID_SEQ"),
            @Parameter(name = "increment_size", value = "1")})
    @Column(name = "id")
    private Long id;
 
    @Lob
    @Column(name="qExpression", length=65535)
    private String expression;
    
    @Column(name="qName")
    private String name;
    
    @Column(name="qSource")
    private String source;
   
    @Column(name="qTarget")
    private String target;
    
    public QueryDefinitionEntity() {        
    }
    
    public QueryDefinitionEntity(QueryDefinition queryDefinition) {
        this.name = queryDefinition.getName();
        this.source = queryDefinition.getSource();
        this.expression = queryDefinition.getExpression();
        this.target = queryDefinition.getTarget().toString();
    }

    public Long getId() {
        return id;
    }
    
    public void setId(Long id) {
        this.id = id;
    }
    
    public String getExpression() {
        return expression;
    }
    
    public void setExpression(String expression) {
        this.expression = expression;
    }
    
    public String getName() {
        return name;
    }
    
    public void setName(String name) {
        this.name = name;
    }
    
    public String getSource() {
        return source;
    }
    
    public void setSource(String source) {
        this.source = source;
    }
    
    public String getTarget() {
        return target;
    }
    
    public void setTarget(String target) {
        this.target = target;
    }

    @Override
    public String toString() {
        return "QueryDefinitionEntity [id=" + id + ", name=" + name + ", source=" + source + ", target=" + target +", {expression=" + expression + "}]";
    }
    
    public QueryDefinition toQueryDefinition() {
        SqlQueryDefinition queryDefinition = new SqlQueryDefinition(name, source);
        queryDefinition.setExpression(expression);
        queryDefinition.setTarget(Target.valueOf(target));
        
        return queryDefinition;
    }
    

}
