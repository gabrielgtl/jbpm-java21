/*
 * Copyright 2026 Red Hat, Inc. and/or its affiliates.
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

package org.jbpm.services.task.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assume.assumeTrue;

import java.lang.reflect.Proxy;
import java.security.Principal;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.security.auth.Subject;

import jakarta.security.jacc.PolicyContext;
import jakarta.security.jacc.PolicyContextHandler;
import org.junit.After;
import org.junit.Test;

public class JAASUserGroupCallbackImplTest {

    @After
    public void clearExternalAdapter() {
        JAASUserGroupCallbackImpl.clearExternalUserGroupAdapter();
    }

    @Test
    public void authenticatedUserWithoutAclGroupStillGetsExternalAdapterRoles() {
        // java.security.acl.Group was removed in Java 14: on Java 21 this branch must not throw NoClassDefFoundError
        JAASUserGroupCallbackImpl.addExternalUserGroupAdapter(userId -> Arrays.asList("admins"));
        JAASUserGroupCallbackImpl callback = callbackFor(subjectWith(principal("john"), principal("Roles")));

        assertThat(callback.getGroupsForUser("john")).containsExactly("admins");
    }

    @Test
    public void rolesAreReadFromAclGroupWhereTheJdkStillHasIt() {
        Class<?> aclGroup = aclGroupOrNull();
        assumeTrue("java.security.acl.Group exists only up to Java 13", aclGroup != null);
        List<Principal> members = Arrays.asList(principal("managers"), principal("users"));
        Principal roles = (Principal) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{aclGroup},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getName":
                    case "toString":
                        return "Roles";
                    case "members":
                        return Collections.enumeration(members);
                    case "hashCode":
                        return System.identityHashCode(proxy);
                    case "equals":
                        return proxy == args[0];
                    default:
                        throw new UnsupportedOperationException(method.getName());
                }
            });
        JAASUserGroupCallbackImpl callback = callbackFor(subjectWith(principal("john"), roles));

        assertThat(callback.getGroupsForUser("john")).containsExactly("managers", "users");
    }

    @Test
    public void subjectComesFromTheJakartaPolicyContext() throws Exception {
        Subject subject = subjectWith(principal("john"));
        registerContainerSubject(subject);
        try {
            assertThat(new JAASUserGroupCallbackImpl("Roles").getSubjectFromContainer()).isSameAs(subject);
        } finally {
            registerContainerSubject(null);
        }
    }

    private static void registerContainerSubject(Subject subject) throws Exception {
        String subjectKey = "javax.security.auth.Subject.container";
        PolicyContext.registerHandler(subjectKey, new PolicyContextHandler() {
            @Override
            public Object getContext(String key, Object data) {
                return subject;
            }

            @Override
            public String[] getKeys() {
                return new String[]{subjectKey};
            }

            @Override
            public boolean supports(String key) {
                return subjectKey.equals(key);
            }
        }, true);
    }

    private static Class<?> aclGroupOrNull() {
        try {
            return Class.forName("java.security.acl.Group");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    private static Principal principal(String name) {
        return () -> name;
    }

    private static Subject subjectWith(Principal... principals) {
        Subject subject = new Subject();
        subject.getPrincipals().addAll(Arrays.asList(principals));
        return subject;
    }

    private static JAASUserGroupCallbackImpl callbackFor(Subject subject) {
        return new JAASUserGroupCallbackImpl("Roles") {
            @Override
            protected Subject getSubjectFromContainer() {
                return subject;
            }
        };
    }
}
