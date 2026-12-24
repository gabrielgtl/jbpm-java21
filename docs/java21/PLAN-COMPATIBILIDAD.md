# Plan de compatibilidad con Java 21

Estado del fork `7.74.1.Final-java21` al 24 de diciembre de 2026 y trabajo que
falta para cerrar la migración. El objetivo es el de la
[guía de migración](../../MIGRACION-JAVA21.md): con las mismas entradas, el
motor produce en Java 21 los mismos resultados y los mismos datos que en el JDK
original. Quedan afuera el paso a `jakarta.*`, los refactors y cualquier
cambio de funcionalidad.

Desde este repositorio se comprueban la compilación, las suites, el enlace de
las dependencias contra el JDK y los formatos serializados. Que el
comportamiento sea idéntico en tu despliegue depende además de cómo corre hoy:
JDK, locale, charset, contenedor, base de datos y extensiones. Por eso el plan
empieza por ese inventario.

## Estado

- **Compilación.** Los 72 módulos del reactor compilan con JDK 21 y Maven
  3.9.12. El bytecode sigue en Java 8 (`release 8`, que fija `kie-parent`),
  como pide la fase 3 de la guía. En un árbol aparte también compilan con
  `-Dmaven.compiler.release=21`, que detecta las APIs quitadas del JDK que
  `release 8` oculta. Solo apareció `java.security.acl`, ya corregido.
- **Pruebas.** El reactor completo, en una sola corrida en JBR 21.0.9 sobre
  `4f2bbe215`, contabilizó 4.407 casos en 35 módulos, con 123 omitidos y sin
  fallos ni errores: la misma cifra que sumaban las corridas por módulo del
  22 de diciembre. Con los cambios, un `clean install` en JBR 21.0.9 ejecutó
  las pruebas de 34 módulos: 3.861 casos, 100 omitidos, sin fallos ni
  errores. Son los mismos casos más los dos de
  `JAASUserGroupCallbackImplTest`, sin los 548 de `jbpm-test-coverage`, que
  solo corren con `-Dintegration-tests`. El consumidor de ejemplo y el
  [laboratorio de reanudación](reanudacion/README.md) pasan con los
  artefactos finales en Temurin 21.0.13.1.
- **Dependencias.** Un escaneo de las referencias de las clases de jBPM y de
  los 240 JAR de terceros que llegan a algún módulo en runtime no encontró
  métodos ni campos quitados del JDK. Las únicas llamadas que siempre fallan
  en Java 21 son `System.setSecurityManager` en Ant (`Permissions`) y en
  `QuartzServer`, el servidor RMI independiente de Quartz. jBPM no usa ninguno
  de los dos caminos. Las clases que faltan son APIs que Java 11 sacó del JDK
  (JAXB, JAX-WS, SAAJ, activation), APIs que en un servidor provee el
  contenedor (JTA y anotaciones JSR-250 en los módulos CDI y EJB) y
  dependencias opcionales de drivers y librerías.
- **Lo que falta** no se resuelve cambiando jBPM sin alterar su
  comportamiento. Son requisitos de runtime o decisiones que dependen del
  despliegue, y cada uno tiene una etapa en el [plan](#plan).

## Cambios aplicados

| Cambio | Problema en Java 21 | Comprobación |
| --- | --- | --- |
| `JAASUserGroupCallbackImpl` (`jbpm-human-task-core`) busca `java.security.acl.Group` por nombre. Si el JDK la trae, lee los roles igual que antes | Java 14 quitó la interfaz. `getGroupsForUser` lanzaba `NoClassDefFoundError`, que su `catch (Exception)` no atrapa, y la llamada fallaba entera | `JAASUserGroupCallbackImplTest` falla en Java 21 sin el cambio. Con el cambio pasa en Java 21, donde el caso del `Group` se omite, y en Java 11 pasan los dos casos |
| El pom raíz gestiona `org.ow2.asm:asm` en 7.3.1 | Nashorn 15.7 se compiló contra ASM 7.3.1 y trae `asm-commons`, `asm-tree`, `asm-util` y `asm-analysis` 7.3.1, pero `kie-parent` fija `asm` en 7.1. Con esa mezcla, presente en 41 módulos, `ClassNode`, `ClassRemapper`, `CheckClassAdapter` y `TraceClassVisitor` no enlazan porque falta `RecordComponentVisitor`. Nashorn usa los dos últimos con `--verify-code` y al imprimir el bytecode que genera | El chequeo de enlace da 8 problemas con la mezcla y ninguno con 7.3.1, y `dependency:tree` muestra todo ASM en 7.3.1. Un proyecto que no hereda de `kie-parent` ya resolvía 7.3.1 desde `nashorn-core` |
| Requisitos de runtime en la [guía de setup](../../SETUP-MAVEN-JAVA21.md#requisitos-de-runtime-en-java-21) y dos pruebas nuevas en el [consumidor de ejemplo](consumidor/) | JAXB y XStream necesitan configuración que la guía no pedía, y el ejemplo no la comprobaba | El consumidor falla sin `jaxb-runtime` ni los flags y pasa con ellos |

## Requisitos de runtime

Valen para el motor embebido. En un servidor de aplicaciones, revisá qué
provee el contenedor antes de empaquetar algo.

| Tema | Qué pasa en Java 21 | Qué hacer |
| --- | --- | --- |
| JAXB | `kie-internal` lee con JAXB el `kie-deployment-descriptor.xml` de cada KJAR (`DeploymentDescriptorIO`). `jbpm-runtime-manager` y `jbpm-kie-services` traen la API sin implementación, y `jbpm-flow` y `jbpm-bpmn2`, ninguna de las dos. Sin implementación, leer el descriptor falla con `NoClassDefFoundError: javax/xml/bind/JAXBContext` en un consumidor de `jbpm-bpmn2`, y con `Unable to read deployment descriptor from xml`, causado por `Implementation of JAXB-API has not been found`, en uno de `jbpm-runtime-manager` | Agregar `org.glassfish.jaxb:jaxb-runtime:2.3.6` con scope `runtime`, que trae también la API y activation. Si el original corre en Java 11, la aplicación ya debería tenerlo; si corre en Java 8, es nuevo |
| Handler WebService (`jbpm-workitems-bpmn2`, CXF 3.4.10) | El cliente dinámico de CXF genera clases desde el WSDL con XJC y las compila en runtime con el compilador del JDK. El módulo declara `jaxb-xjc` solo para sus pruebas | Si se usa, agregar además `org.glassfish.jaxb:jaxb-xjc:2.3.6` y correr en un JDK completo, no en una imagen JRE. Probarlo contra el servicio real |
| XStream | jBPM serializa con XStream los eventos de auditoría por JMS (`jbpm-audit`, `jbpm-human-task-audit`, `jbpm-case-mgmt`), los valores de variables `Object` en definiciones (`ObjectDataType`) y las unidades de `DeploymentStore`. De 49 tipos del JDK, Java 21 sin flags procesa 32 y lee 33 de los XML que escribió Java 11 | Los cuatro `--add-opens` de la guía de setup, en la JVM de la aplicación y en el Surefire de sus pruebas. Con ellos procesa los 49 y cada versión lee lo que escribe la otra. El XML coincide salvo en `TimeZone`, donde XStream guarda la tabla interna del JDK que escribe: entre Temurin 11.0.33.1 y 21.0.13.1 el valor leído da los mismos offsets de 1900 a 2100, pero no es `equals` al `TimeZone` local |
| Weld 3.1 fuera de un servidor (`jbpm-services-cdi`, `jbpm-executor-cdi`) | Weld abre `ClassLoader.defineClass` por reflexión | `--add-opens java.base/java.lang=ALL-UNNAMED`, ya incluido en los de XStream |

## Decisiones que dependen del despliegue

Cada una se decide con los datos de la
[etapa 1](#1-inventario-del-runtime-original).

### Roles desde un `Group` JAAS

Java 14 quitó `java.security.acl.Group`, así que ningún principal puede
implementarla. `JAASUserGroupCallbackImpl` toma los roles de un principal
`Group` llamado `Roles` (configurable) del Subject del contenedor. Con la
corrección ya no falla, pero en Java 21 esa fuente no devuelve roles; los de
un adaptador externo siguen llegando.

Si el despliegue usa este callback (`-Dorg.jbpm.ht.callback=jaas` o
configuración propia) y sus roles vienen de ese grupo, hay que elegir otra
fuente: un `UserGroupAdapter` externo u otro callback (`db`, `ldap`, `props`).
Leer roles de otro tipo de principal sería funcionalidad nueva y requiere su
propia decisión.

### Charset por defecto

Desde Java 18 es UTF-8 en todos los sistemas
([JEP 400](https://openjdk.org/jeps/400)). Antes salía del locale:
windows-1252 en un Windows en español o inglés y, en un contenedor sin locale
(`LANG=C`), US-ASCII, como se midió con Java 11 en esta máquina.

jBPM lee o escribe texto sin charset explícito en las plantillas FreeMarker de
formularios (`FreemakerFormProvider`, `InMemoryFormProvider`), en la fuente
codificada de los procesos (`KModuleDeploymentService`) y en el XML que
reprocesan `ProcessInstanceImpl` y `BPMN2DataServiceImpl`. Lo mismo puede
pasar en Drools y en el código propio. Las suites no lo detectan porque
`kie-parent` las corre con `-Dfile.encoding=UTF-8`.

Si el original corre en UTF-8, no cambia nada. Si no, `-Dfile.encoding=COMPAT`
en Java 21 conserva la regla anterior. La otra opción es adoptar UTF-8 y
probar textos con acentos en formularios, nombres de procesos y variables.

### Fechas como texto localizado

Java 9 pasó a CLDR los datos de locale, y Java 21 trae una versión más nueva
que Java 11. En esta máquina, la fecha media de es-AR es `24 dic. 2026` en
Java 11 y `24 dic 2026` en Java 21, y la hora de en-US lleva en Java 21 un
espacio angosto (U+202F) antes de `AM`. Cada versión falla al parsear el
texto de la otra.

`ObjectDataType` convierte texto a `Date` con `yyyy-MM-ddHH:mm:ss`,
`yyyy-MM-dd` y `HH:mm:ss`; si no coincide, prueba los formatos de `DateFormat`
del locale por defecto. Pasan por ahí los resultados de work items que vuelven
como texto (`ExtendedNodeInstanceImpl`), los valores por defecto de variables
(`VariableScopeInstance`), las tareas de reglas (`RuleSetNodeInstance`) y los
metadatos del XML (`MetaValueHandler`).

Si no hay fechas en formato localizado, no hay nada que hacer. Si las hay y el
original es Java 8, `-Djava.locale.providers=COMPAT,CLDR` usa en Java 21 los
datos de locale de Java 8 (la fecha es-AR sale `24/12/2026`). COMPAT está
deprecado en Java 21 y
[JDK 23 lo quitó](https://bugs.openjdk.org/browse/JDK-8325889). Si el original
es Java 11, ningún flag reproduce su CLDR, y esos valores tienen que llegar en
ISO.

### Contenedor

JBoss EAP 7.4 soporta Java 8, 11 y 17, este último desde el Update 7, y no
Java 21. Spring Boot 2.7.18, la última versión con `javax`, admite de Java 8 a
21 y no tiene soporte OSS desde noviembre de 2023. No se ejecutaron
`jbpm-executor-ejb`, `jbpm-services-ejb-impl`, `jbpm-services-ejb-client` ni
`jbpm-container-test`, que necesitan un servidor. KIE Server y Business
Central no están en este repositorio.
[Configuraciones de EAP 7.4](https://access.redhat.com/articles/6961884) ·
[Requisitos de Spring Boot 2.7.18](https://docs.spring.io/spring-boot/docs/2.7.18/reference/html/getting-started.html) ·
[Fin del soporte OSS de 2.7](https://spring.io/blog/2023/11/23/spring-boot-2-7-18-available-now/)

- **Motor embebido en Java SE o en Spring Boot 2.7.18:** seguir el plan.
- **EAP 7.4:** Java 21 queda fuera de su matriz. Decidir entre Java 17 en
  EAP 7.4, con su propia corrida del fork en 17, u otro contenedor. Si el
  contenedor nuevo exige `jakarta.*`, es otro alcance.
- **KIE Server o Business Central:** incorporar sus repositorios y pruebas,
  como pide la guía de migración.

## Riesgos a cubrir con datos reales

| Tema | Detalle | Cómo cubrirlo |
| --- | --- | --- |
| MVEL 2.5.2.Final | 7.74.1 trae MVEL 2.4.15.Final, que referencia `java.lang.Compiler`, quitada en Java 21. Maven Central no tiene una 2.4 posterior, así que el fork usa 2.5.2. Las suites pasan | Ejecutar con datos reales las expresiones MVEL propias (condiciones, scripts, mapeos y reglas con dialecto MVEL) y comparar con el original |
| Nashorn 15.7 | Java 15 sacó Nashorn del JDK. El fork usa `org.openjdk.nashorn:nashorn-core:15.7`, compilado para Java 11, así que sus artefactos no ejecutan JavaScript en Java 8 | Correr los scripts JavaScript de los BPMN. La vuelta a Java 8 usa los artefactos originales, como en el laboratorio |
| Números como texto | Java 19 cambió `Double.toString` y `Float.toString`: `1.0E23` se escribe `9.999999999999999E22` en Java 11 y `1.0E23` en Java 21. `VariableInstanceLog` guarda el `toString()` de cada variable | Al comparar la auditoría, tratar esos textos como el mismo número. El valor de la variable no cambia |
| Zona horaria | Cada build del JDK trae su tzdata. En `America/Asuncion`, los JDK de esta máquina dan −03:00 para julio de 2026 y −04:00 para julio de 2023; un JDK sin esa actualización da −04:00 también en 2026 | Registrar la build del JDK original y comparar los offsets de las zonas que usan timers y fechas |
| Persistencia | Hibernate 5.3.20 genera proxies con Byte Buddy 1.10.3, anterior a Java 21. Esas versiones, Narayana 5.9.0, Quartz 2.3.2 y H2 1.4.197 pasan las suites | Fase 4 con el motor de base, el driver JDBC y las entidades reales |
| TLS y algoritmos | Java 21 rechaza por defecto protocolos y algoritmos que builds viejas de Java 8 u 11 aceptaban, como TLS 1.0 y 1.1 | Probar desde Java 21 cada integración: REST, WebService, correo, LDAP y JDBC con TLS |
| SecurityManager | Desde Java 18, `System.setSecurityManager` falla en runtime salvo con `-Djava.security.manager=allow`. Activarlo desde la línea de comandos sigue funcionando, con un aviso | Si el original corre con SecurityManager, replicar la configuración y probarla |

## Herramientas y CI

| Tema | Detalle | Qué hacer |
| --- | --- | --- |
| Flags de la JVM | Temurin 21.0.13.1 no arranca con `-XX:+UseConcMarkSweepGC`, `-XX:+AggressiveOpts` ni `-XX:+PrintGCDateStamps` (`Unrecognized VM option`). El JDK 21 por defecto de esta máquina es JBR, la build de JetBrains, que trae `IgnoreUnrecognizedVMOptions=true` y arranca con cualquier flag | Probar los flags del original con la build de JDK 21 que va a producción |
| Build del JDK | Las dos corridas del reactor usaron JBR 21.0.9; la instalación, el consumidor y el laboratorio, Temurin 21.0.13.1. Entre builds cambian la tzdata, la tabla interna de `ZoneInfo` que guarda XStream y valores por defecto como `IgnoreUnrecognizedVMOptions` | Hacer la fase 4 y la CI con la build de producción |
| CI | El workflow heredado corría la build-chain de kiegroup con JDK 8 y 11 y Maven 3.8.1. En el fork arma la URL de su definición con el dueño del fork, `<dueño>/droolsjbpm-build-bootstrap`, que no existe, y falla con `Invalid definition file`. Con la de kiegroup construiría sus ramas `main`, y en Java 8 los artefactos del fork no cargan Nashorn 15.7 | Reemplazado por un workflow propio, descrito en la [etapa 5](#5-ci-y-publicación). Falta verlo pasar en GitHub |
| JaCoCo | `kie-parent` fija 0.8.5; Java 21 se soporta desde 0.8.11 | Solo si se mide cobertura en Java 21 |

## Plan

### 1. Inventario del runtime original

Completa la fase 0 de la guía de migración. Con el proceso original en
marcha:

```bash
pid=PID_DEL_PROCESO_ORIGINAL
jcmd "$pid" VM.version
jcmd "$pid" VM.command_line
jcmd "$pid" VM.system_properties | grep -E '^(java\.(vendor|version)|file\.encoding|sun\.jnu\.encoding|user\.(language|country|timezone)|java\.locale\.providers|java\.security\.manager)='
```

Si el runtime no trae `jcmd`, la línea de comandos sale del log de arranque o
de `ps -o args= -p "$pid"`, y las propiedades, de
`java -XshowSettings:properties -version` ejecutado con el mismo usuario,
variables de entorno y flags.

Registrá además:

- el callback de usuarios y grupos, y de dónde salen los roles;
- los handlers e integraciones en uso: WebService, REST, correo, LDAP,
  auditoría por JMS y CDI;
- las variables de fecha de cada KJAR y de dónde reciben su valor, empezando
  por `grep -rl 'structureRef="java.util.Date"' src/main/resources`;
- los GAV, el contenedor, el motor de base, el driver JDBC, el gestor JTA y
  la configuración de Quartz que ya pide la guía de migración.

**Criterio de salida:** una tabla con JDK y build, `file.encoding`, locale,
zona, flags, contenedor, callback, handlers e integraciones, que resuelve cada
punto de [Decisiones](#decisiones-que-dependen-del-despliegue).

### 2. Configuración del runtime en Java 21

1. Agregá `jaxb-runtime` 2.3.6 y, si usás el handler WebService, `jaxb-xjc`
   2.3.6.
2. Agregá a la JVM:

   ```text
   --add-opens java.base/java.lang=ALL-UNNAMED
   --add-opens java.base/java.util=ALL-UNNAMED
   --add-opens java.base/java.util.concurrent=ALL-UNNAMED
   --add-opens java.base/sun.util.calendar=ALL-UNNAMED
   ```

   Según la etapa 1, sumá `-Dfile.encoding=COMPAT` si el original no corría
   en UTF-8 y se decide conservar su charset, y
   `-Djava.locale.providers=COMPAT,CLDR` si el original es Java 8 y hay
   fechas localizadas como texto.
3. Sacá los flags del original que Java 21 rechaza. Verificalos con la build
   de producción: `"$JAVA21_HOME/bin/java" FLAGS_DEL_ORIGINAL -version`.
4. Si el despliegue toma roles del `Group` JAAS, configurá la fuente elegida.

**Criterio de salida:** la aplicación arranca en Java 21 y ejecuta de punta a
punta un proceso con una tarea humana, sin `Unrecognized VM option`,
`InaccessibleObjectException`, `JAXBException` ni `NoClassDefFoundError` en
el log.

### 3. Contenedor

Aplicá la decisión de [contenedor](#contenedor). Si es EAP 7.4 con Java 17,
corré el reactor del fork en ese JDK antes de la etapa 4.

**Criterio de salida:** contenedor y JDK acordados y registrados en la guía
de migración, con la corrida que los respalda.

### 4. Validación con datos y vuelta atrás

Es la fase 4 de la guía de migración. Partí del
[laboratorio de reanudación](reanudacion/README.md) o de una prueba
equivalente sobre una copia de la base real, y agregá lo que el laboratorio
todavía no cubre:

- variables de los tipos que usa el despliegue: `Date`, `BigDecimal`,
  `Double`, colecciones (`TreeMap`, `List.of`, `Arrays.asList`), objetos
  propios y, si se usan, entidades JPA y documentos;
- una variable `Object` con valor en el BPMN, que pasa por XStream;
- tareas humanas asignadas a grupos, con el callback real;
- timers en hora local;
- auditoría por JMS, si se usa;
- los scripts MVEL y JavaScript y las reglas propias;
- cada integración externa, contra un entorno controlado.

**Criterio de salida:** los de la fase 4 y, para las mismas entradas, los
mismos resultados y la misma auditoría que el original, salvo el texto de
números descrito en [Riesgos](#riesgos-a-cubrir-con-datos-reales).

### 5. CI y publicación

`.github/workflows/pull_request.yml` reemplaza la build-chain de kiegroup. En
cada PR, en cada push a `migration/**` y a pedido, corre con Temurin 21 y
Maven 3.9.12, cuya suma SHA-512 verifica, los mismos comandos que pasaron en
local:

```bash
settings=docs/java21/maven-settings.xml
mvn -B -ntp -s "$settings" -fae -Dintegration-tests test
mvn -B -ntp -s "$settings" -DskipTests install
mvn -B -ntp -s "$settings" -f jbpm-java21-bom/pom.xml install
mvn -B -ntp -s "$settings" -f docs/java21/consumidor/pom.xml clean test
```

Si algo falla, guarda los reportes de Surefire como artefacto. Si la
producción usa otra build de JDK 21, cambiá `distribution` en el workflow.
Un job con JDK 11 como referencia del original queda para cuando la suite del
fork esté verificada en ese JDK. La publicación sigue la fase 5 de la guía de
migración.

**Criterio de salida:** CI verde en cada PR de la rama.

## Evidencia

Logs y salidas en `.local/evidence/`, local y excluida de Git:

| Archivo | Contenido |
| --- | --- |
| `dec24-java21-reactor-test.log` | Reactor completo en JBR 21.0.9 sobre `4f2bbe215`, en una sola corrida |
| `dec24-clean-install-jbr21-surefire-summary.txt` | Resumen de los reportes de Surefire del `clean install` con los cambios, en JBR 21.0.9 |
| `dec24-temurin21-install.log`, `dec24-temurin21-reactor-test-interrumpida.log` | Instalación del fork en Temurin 21.0.13.1, y la suite en ese JDK, que se cortó en `jbpm-runtime-manager` porque otro build en la misma carpeta borró `jbpm-flow/target/` (hasta ahí, 2.499 casos sin fallos) |
| `dec24-release21-diagnostic-compile.log` | Diagnóstico con `release 21` antes de corregir JAAS: falla en `jbpm-human-task-core` |
| `dec24-release21-diagnostic-compile-2.log`, `dec24-release21-diagnostic-test-coverage.log` | El mismo diagnóstico con la corrección: compilan los 72 módulos |
| `dec24-jaas-*.log` | Prueba de JAAS: original en Java 11, falla en Java 21, corrección en 21 y en 11 |
| `dec24-consumidor-red.log`, `dec24-consumidor-green.log`, `dec24-consumidor-tree.log` | Consumidor de ejemplo sin y con `jaxb-runtime` y los flags, y su árbol de dependencias |
| `dec24-reanudacion-temurin21.log` | Laboratorio de reanudación con los artefactos finales y el fork en Temurin 21.0.13.1 (`.local/reanudacion/trial-M2cii8/`) |
| `dec24-probes/` | Fuentes y salidas de los probes: escaneo del JDK (`jdk-scan.txt`), enlace de ASM, XStream entre versiones, `TimeZone`, CLDR, charset y números, y la reproducción de JAXB |

## Lo que este repositorio no cubre

- Los módulos EJB y `jbpm-container-test`, que necesitan un servidor de
  aplicaciones.
- Falta repetir con los cambios la suite completa en Temurin 21.0.13.1,
  incluido `jbpm-test-coverage` con `-Dintegration-tests`.
- Una corrida en Java 17, si el contenedor es EAP 7.4.
- El inventario y los datos reales de las etapas 1 y 4.
- Java 8: no hay un JDK 8 en esta máquina. La vuelta a Java 8 usa los
  artefactos originales.
