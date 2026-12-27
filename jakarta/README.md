# jBPM 7.74.1 con Jakarta y Spring Boot 3

Corte del 24 de diciembre de 2026 en la rama `migration/java21-jakarta`, basada en `4f2bbe215` y actualizada con `migration/java21-7.74.1` hasta `1972be6df`. La versión del fork es `7.74.1.Final-java21-jakarta`. El objetivo es ejecutar el motor embebido en Java 21 y conservar los datos del jBPM original.

## Estado al cierre

| Comprobación | Resultado |
| --- | --- |
| Compilación | Los 72 proyectos del reactor compilan e instalan en una sola pasada |
| Instalación desde cero | Correcta con un clon y un repositorio Maven vacíos, siguiendo Cómo retomar hasta el laboratorio |
| Regresión completa en H2 | 4.409 pruebas en 35 módulos, sin fallos y con 124 omitidas |
| Starter con Spring Boot 3.5.16 | Seis pruebas correctas en H2: motor en memoria, transacción compartida con la aplicación, rollback, reinicio, temporizador y sesión por proceso. Las cuatro de persistencia pasan también en PostgreSQL 16 |
| Persistencia y vuelta a Java 11 | Recorrido correcto en H2 1.4.197 y en PostgreSQL 18.6, con Hibernate 6.6.53.Final y Narayana 7.2.2.Final en el tramo Java 21 |
| Esquema | El volcado de estructura coincide en los tres pasos: 538 líneas en H2 y 2.901 en PostgreSQL |
| Suites de persistencia en PostgreSQL 18.6 | 1.795 pruebas en 8 módulos: 11 fallan por cómo están escritas y 26 omitidas. Ver [PostgreSQL](#postgresql) |
| EJB en WildFly 36.0.1.Final | `jbpm-executor-ejb` 11 de 11 y `jbpm-services-ejb-impl` 117 de 117 |

La regresión corrió dos veces después del merge `6b348cd44`, la segunda con los comandos del workflow de CI. La primera dio un error intermitente, descrito abajo, y la segunda ninguno. Los EJB corrieron sobre ese merge y el laboratorio en H2 se repitió con el workflow. El merge trae la lectura de roles JAAS en Java 14 o superior y ASM 7.3.1. Las dos pruebas de más frente a la referencia `javax` son las de JAAS, y una se omite en Java 21. La instalación desde cero, el laboratorio en PostgreSQL y sus suites corrieron antes, sobre `0125d6088`, y `jbpm-kie-services` se repitió con `e9f3d653b`. Los registros están en `.local/regresion-merge/` y `.local/check3/`.

Las pruebas con plazos dependen del reloj. Dos fallaron alguna vez con la máquina cargada:

- `GlobalThreadPoolTimerServiceTest.testIntermediateTimerWithGlobalTestServiceSimulateCMT` dio un error en la primera regresión del merge. Pasó en las cuatro anteriores, tres de tres veces por separado y en las dos repeticiones de `jbpm-test-coverage`. Parece una carrera de la prueba: consulta el proceso cuando sale el último temporizador, que puede no haber confirmado su transacción.
- `GlobalQuartzRAMTimerServiceTest` falló un caso y pasó tres de tres veces sola.

`docs/java21/PLAN-COMPATIBILIDAD.md` y `docs/java21/consumidor` describen la versión `javax`. Sus dependencias y su configuración de JAXB no valen tal cual para esta rama.

El [laboratorio](lab/BootLab.java) arranca tres JVM sobre el mismo archivo. jBPM original crea procesos en Java 11. El starter en Java 21 los reanuda y crea otros con un usuario sin permisos de DDL. Java 11 vuelve a abrir la base y continúa los procesos. Se comprueban señal, tarea humana y temporizador.

## Cómo retomar

Desde la raíz del repositorio, con Bash, JDK 21 y Maven 3.8.1. La primera preparación necesita acceso a los repositorios configurados. Usá un repositorio Maven separado de cualquier ejecución anterior que siga usando sus JAR.

```bash
export JAVA_HOME="$PWD/.local/toolchains/temurin21"
export PATH="$JAVA_HOME/bin:$PWD/.local/toolchains/apache-maven-3.8.1/bin:$PATH"
export REPO="$PWD/.local/m2-jakarta-rebuild"
export SETTINGS="$PWD/docs/java21/maven-settings.xml"
export MVN="$(command -v mvn)"
args=(-B -ntp -s "$SETTINGS" "-Dmaven.repo.local=$REPO")
jakarta/tools/prepare.sh -s "$SETTINGS" "-Dmaven.repo.local=$REPO"
mvn "${args[@]}" -pl :jbpm-test,:jbpm-test-coverage -am -DskipTests install
mvn "${args[@]}" -f jbpm-java21-bom/pom.xml install
mvn "${args[@]}" -f jakarta/pom.xml install
export JDK_ORIGINAL="$PWD/.local/toolchains/temurin11"
jakarta/lab/run.sh
```

Para repetir la regresión del motor y revisar los conectores por separado, usá la misma terminal. Las pruebas de red levantan servicios locales. Evitá ejecutar dos compilaciones del mismo módulo a la vez. Las pruebas con KJAR usan `~/.m2` y el directorio temporal común, así que dos módulos en paralelo pueden pisarse. `.local/check3/regresion.sh DIR` da a cada JVM su propia copia y corre todo en unos 15 minutos con cinco JVM de pruebas.

```bash
mvn "${args[@]}" -fae -pl :jbpm-test,:jbpm-test-coverage -am -Dintegration-tests -DskipTests=false test
mvn "${args[@]}" -fae -pl :jbpm-executor-cdi,:jbpm-services-cdi,:jbpm-workitems-bpmn2,:jbpm-workitems-email,:jbpm-xes,:jbpm-db-scripts -am test
```

## CI

[El workflow](../.github/workflows/pull_request.yml) corre en GitHub en cada push a `migration/java21-jakarta`, en cada PR y a pedido. Cuatro trabajos en paralelo preparan e instalan el fork con Temurin 21 y Maven 3.8.1. Tres se reparten los 35 módulos de la regresión y el cuarto prueba el starter y el laboratorio en H2. Los cambios que solo tocan archivos `.md` no lo disparan. Las suites EJB y las de PostgreSQL no están incluidas: hay que correrlas a mano.

## Uso en la aplicación

Importá `org.jbpm:jbpm-java21-bom:7.74.1.Final-java21-jakarta` en `dependencyManagement` antes del BOM de Boot. Agregá esta dependencia y consultá el [ejemplo probado](src/test/java/org/jbpm/boot/JbpmAutoConfigurationTest.java).

```xml
<dependency>
  <groupId>org.jbpm</groupId>
  <artifactId>jbpm-spring-boot3-starter</artifactId>
  <version>7.74.1.Final-java21-jakarta</version>
</dependency>
```

La aplicación configura `spring.datasource.*`, declara un bean `UserGroupCallback` con sus usuarios y grupos, y deja sus BPMN en `src/main/resources/processes/`. El starter crea:

- Narayana como gestor de transacciones de Spring y del motor. `@Transactional` confirma o revierte juntos los datos de la aplicación y el proceso.
- Un pool [Agroal](https://agroal.github.io) que participa en esas transacciones. Se ajusta con `spring.datasource.agroal.*`.
- La unidad JPA de jBPM, `jbpmEntityManagerFactory`, separada de la que Boot crea para la aplicación.
- `RuntimeManager`, `TaskService` y `AuditLogService`, listos para inyectar.

Cada bean cede ante uno propio. Un `RegisterableItemsFactory` propio registra work item handlers y listeners. Si la aplicación declara su `RuntimeEnvironment`, el starter solo crea el `RuntimeManager`.

| Propiedad | Valor por defecto | Uso |
| --- | --- | --- |
| `jbpm.runtime.id` | `default-singleton` | Se guarda con cada proceso. Fijalo y no lo cambies con procesos pendientes |
| `jbpm.runtime.strategy` | `singleton` | También `per-process-instance` y `per-request` |
| `jbpm.processes` | `classpath*:processes/**/*.bpmn2` y `.bpmn` | Dónde buscar los procesos |
| `jbpm.jpa.properties[...]` | vacío | Propiedades de Hibernate para la unidad de jBPM |
| `jbpm.transaction.log-dir` | `transaction-logs` | Registro de Narayana. Uno por instancia de la aplicación |
| `jbpm.transaction.node-id` | `1` | Identificador de Narayana, único por instancia |

Límites:

- El esquema no se crea ni se modifica. En producción usá los scripts de `jbpm-db-scripts`, sin la variante `springboot`. Para desarrollo sirve `jbpm.jpa.properties[hibernate.hbm2ddl.auto]=create`.
- H2 2.x necesita `;NON_KEYWORDS=VALUE` en la URL.
- Está probado con una sola base de datos por transacción. El starter no arranca la recuperación de Narayana, necesaria si se suma otro recurso XA, como una cola JMS.
- Para usar el motor en memoria, sin base de datos, excluí `AgroalDataSourceAutoConfiguration` y `DataSourceAutoConfiguration`, como hace [la prueba](src/test/java/org/jbpm/boot/JbpmAutoConfigurationTest.java).

Las [pruebas de persistencia](src/test/java/org/jbpm/boot/JbpmPersistenceTest.java) usan H2. Para otra base vacía y descartable, porque recrean el esquema:

```bash
mvn "${args[@]}" -f jakarta/pom.xml test -Dtest=JbpmPersistenceTest \
  "-DargLine=-Dspring.datasource.url=jdbc:postgresql://localhost/prueba -Dspring.datasource.username=u -Dspring.datasource.password=p"
```

## PostgreSQL

`jakarta/lab/run.sh` repite el recorrido Java 11, 21 y 11 sobre un PostgreSQL temporal con `LAB_DB=postgresql`. Las suites de persistencia se corren aparte. Usan otra base temporal y necesitan `initdb`, `pg_ctl` y `createdb` en el `PATH`:

```bash
jakarta/tools/pg-tests.sh .local/pg-tests
```

Las pruebas en PostgreSQL mostraron tres errores que H2 no deja ver. Los tres están corregidos:

- **Generadores de id.** El port usaba `IDENTITY` en todas las bases y el primer alta fallaba con el id nulo. Ahora cada entidad usa la estrategia `native` de Hibernate con el nombre de secuencia original: secuencia en PostgreSQL y Oracle, identidad en H2, MySQL y SQL Server.
- **Tareas para usuarios nuevos.** Crear una tarea para un usuario o grupo que no estaba en la base fallaba con `TransientObjectException`. Ahora `JPATaskPersistenceContext` inserta el usuario o grupo al persistirlo.
- **Variables que faltaban en las búsquedas avanzadas.** `AdvanceRuntimeDataService` perdía variables sin avisar porque sus consultas no tenían `ORDER BY`. El defecto viene de jBPM 7.74.1, así que un sistema con la versión original en PostgreSQL también puede tenerlo.

El script termina con error porque fallan 11 pruebas que no son portables a PostgreSQL:

| Módulo | Fallos | Motivo |
| --- | --- | --- |
| `jbpm-executor` | 3 | Levantan su propio servidor H2 |
| `jbpm-runtime-manager` y `jbpm-case-mgmt-impl` | 4 | Leen `SessionInfo` fuera de una transacción, y PostgreSQL no permite leer así sus objetos grandes |
| `jbpm-kie-services`, `QueryServiceImplTest` | 3 | Dos usan un KJAR con sintaxis de H2 y otra un SQL que PostgreSQL rechaza |
| `jbpm-kie-services`, `TaskQueryBuilderTest` | 1 | Supone un orden de tareas que la consulta no garantiza |

## WildFly

Los módulos EJB se probaron en WildFly 36.0.1.Final con el perfil `standalone-full.xml`, que incluye JMS. Con el servidor descomprimido en `WILDFLY`:

```bash
mvn "${args[@]}" -pl :jbpm-executor-ejb,:jbpm-services-ejb-impl,:jbpm-services-ejb-timer -DskipTests=false "-Djboss.server.home=$WILDFLY" verify
```

Un WAR propio necesita lo mismo que el de prueba:

- `hibernate.jpa.compliance.query=false` en `persistence.xml`. WildFly activa JPQL estricto y las consultas del motor usan HQL.
- El módulo `jdk.dynalink` en [jboss-deployment-structure.xml](../jbpm-services/jbpm-services-ejb/jbpm-services-ejb-impl/src/test/resources/jboss-deployment-structure.xml). MVEL lo usa.
- `NON_KEYWORDS=VALUE` en la URL si la base es H2 2.x, porque el esquema tiene columnas `value`.

El callback de usuarios `jaas` (`-Dorg.jbpm.ht.callback=jaas`) lee el usuario conectado, pero no sus roles: el `Subject` de WildFly 36 solo trae el nombre. Se comprobó con un WAR protegido y un usuario con rol. Para que las tareas por grupo funcionen, registrá un `UserGroupAdapter` o usá otro callback (`db`, `ldap`, `props`).

Las pruebas EJB no se actualizaban desde 2017 a 2019 y varias esperaban el comportamiento de entonces. Se alinearon con las equivalentes de `jbpm-kie-services` y `jbpm-executor`. `EjbTimerServiceIntegrationTest` sigue omitida, como en el proyecto original.

## Pendientes antes de desplegar

1. Adaptar los KJAR propios que tengan entidades JPA o clases JAXB. Si conservan anotaciones `javax`, el motor las ignora sin avisar: faltan columnas como `MAP_VAR_ID` o la clase no se registra. Pasó con cinco KJAR de prueba, que se adaptaron con [Port.java](tools/Port.java).
2. Validar una copia de la base real con los GAV de origen, procesos activos y permisos restringidos. No habilitar creación o actualización automática del esquema en producción.
3. Probar MySQL, Oracle y SQL Server si se van a usar. En SQL Server, el DDL de la variante `springboot` crea secuencias y el fork espera columnas de identidad: esa combinación no funciona con los generadores actuales.
4. Portar `jbpm-container-test` si hace falta. Apunta a EAP 7, Tomcat 9, WebLogic 12 y WebSphere 9, todos `javax`. `jbpm-services-ejb-client` está excluido desde el proyecto original: son pruebas manuales contra un servidor ya instalado.
5. Probar KIE Server y OSGi. KIE Server está en otro repositorio y habría que portarlo aparte.
6. Revisar los artefactos adaptados antes de distribuirlos. Por ahora son locales.

Las pruebas CDI usan Weld 5.1.5.Final con `weld-api` 5.0.SP3, CDI 4.0.1, Arquillian 1.7.2.Final y `arquillian-weld-embedded` 3.0.2.Final, todos artefactos oficiales. Hay que mover esas versiones juntas: con `weld-api` 3.1 Weld vuelve a buscar clases `javax`.

[prepare.sh](tools/prepare.sh) usa [ASM](tools/Port.java) para adaptar dependencias binarias seleccionadas de KIE/Drools y bibliotecas de prueba. Aísla ANTLR 4.9.2 de FEEL para permitir que Hibernate use ANTLR 4.13.2. Maven Embedder y Guice aún requieren las API antiguas de inyección y CDI en los módulos que usan KIE CI. El sufijo del fork separa los artefactos de las versiones comunitarias.

Spring Boot 3.5.16 cerró el [soporte comunitario de la serie 3.x](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). Revisar el soporte disponible para el despliegue.
