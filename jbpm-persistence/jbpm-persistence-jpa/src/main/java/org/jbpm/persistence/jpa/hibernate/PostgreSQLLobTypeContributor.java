/*
 * Copyright 2020 Red Hat, Inc. and/or its affiliates.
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

package org.jbpm.persistence.jpa.hibernate;

import org.hibernate.boot.model.TypeContributions;
import org.hibernate.boot.model.TypeContributor;
import org.hibernate.dialect.Dialect;
import org.hibernate.engine.jdbc.spi.JdbcServices;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.StandardBasicTypes;
import org.hibernate.type.descriptor.java.PrimitiveByteArrayJavaType;
import org.hibernate.type.descriptor.java.StringJavaType;
import org.hibernate.type.descriptor.jdbc.BinaryJdbcType;
import org.hibernate.type.descriptor.jdbc.LongVarcharJdbcType;
import org.hibernate.type.internal.NamedBasicTypeImpl;

public class PostgreSQLLobTypeContributor implements TypeContributor {

    @Override
    public void contribute(TypeContributions typeContributions, ServiceRegistry serviceRegistry) {
        final Dialect dialect = serviceRegistry.getService(JdbcServices.class).getDialect();
        if (dialect instanceof org.hibernate.dialect.PostgreSQLDialect) {
            if (Boolean.getBoolean("org.kie.persistence.postgresql.useBytea")) {
                typeContributions.contributeType(new NamedBasicTypeImpl<>(PrimitiveByteArrayJavaType.INSTANCE, BinaryJdbcType.INSTANCE, StandardBasicTypes.MATERIALIZED_BLOB.getName()), StandardBasicTypes.MATERIALIZED_BLOB.getName());
            }
            if (Boolean.getBoolean("org.kie.persistence.postgresql.useText")) {
                typeContributions.contributeType(new NamedBasicTypeImpl<>(StringJavaType.INSTANCE, LongVarcharJdbcType.INSTANCE, StandardBasicTypes.MATERIALIZED_CLOB.getName()), StandardBasicTypes.MATERIALIZED_CLOB.getName());
            }
        }

    }

}