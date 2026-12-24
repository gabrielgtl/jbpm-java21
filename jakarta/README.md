# jBPM 7.74.1 con Jakarta y Spring Boot 3

Corte del 24 de diciembre de 2026 en la rama `migration/java21-jakarta`, basada en `4f2bbe215`. El trabajo queda local y sin publicar. La versión del fork es `7.74.1.Final-java21-jakarta`. El objetivo es ejecutar el motor embebido en Java 21 y conservar los datos del jBPM original.

## Estado al cierre

| Comprobación | Resultado |
| --- | --- |
| Compilación | Los 72 proyectos del reactor compilan e instalan en una sola pasada |
| Regresión completa, sobre una única revisión | 4.407 pruebas en 35 módulos, 123 omitidas y un fallo en la corrida, `BusinessCalendarTest.testTimerBusinessHour`. Repetida sola, la clase pasó tres de tres veces |
| Starter con Spring Boot 3.5.16 | Dos pruebas correctas, incluido un BPMN completo en memoria |
| Persistencia y vuelta a Java 11 | Recorrido correcto en H2 1.4.197 con Hibernate 6.6.53.Final y Narayana 7.2.2.Final en el tramo Java 21 |
| Esquema | Las 538 líneas del volcado de estructura coinciden en los tres pasos |

La cantidad de pruebas y de omitidas coincide con la referencia de la rama `javax` en Java 21. El fallo es una carrera de la prueba original: espera 2 segundos y Quartz arranca con 2 segundos de demora. No se modificó. Los registros están en `.local/regresion-final/`, salvo los tres casos de `jbpm-services-ejb-timer` y las repeticiones, que quedaron en `.local/check3/`. No se ejecutaron `jbpm-executor-ejb`, `jbpm-services-ejb-impl`, `jbpm-services-ejb-client` ni `jbpm-container-test`, que necesitan un servidor de aplicaciones.

El [laboratorio](lab/BootLab.java) arranca tres JVM sobre el mismo archivo. jBPM original crea procesos en Java 11. El starter en Java 21 los reanuda y crea otros con un usuario sin permisos de DDL. Java 11 vuelve a abrir la base y continúa los procesos. Se comprueban señal, tarea humana y temporizador. La última ejecución correcta del laboratorio quedó en `.local/reanudacion-jakarta/trial-MeUB3T`, sobre la revisión actual.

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

## Uso en la aplicación

Importá `org.jbpm:jbpm-java21-bom:7.74.1.Final-java21-jakarta` en `dependencyManagement` antes del BOM de Boot. Agregá esta dependencia y consultá el [ejemplo probado](src/test/java/org/jbpm/boot/JbpmAutoConfigurationTest.java).

```xml
<dependency>
  <groupId>org.jbpm</groupId>
  <artifactId>jbpm-spring-boot3-starter</artifactId>
  <version>7.74.1.Final-java21-jakarta</version>
</dependency>
```

La aplicación aporta un bean `RuntimeEnvironment` con los BPMN y el callback de usuarios. Si hay un único candidato y falta un `RuntimeManager`, el starter crea un gestor singleton y lo cierra con el contexto. Fijá `jbpm.runtime.id` de forma estable. Para persistir, configurá además la unidad JPA, la fábrica de entidades y JTA. El laboratorio usa infraestructura de prueba y no configura automáticamente Spring Data.

## Pendientes antes de desplegar

1. Adaptar los KJAR propios que tengan entidades JPA o clases JAXB. Si conservan anotaciones `javax`, el motor las ignora sin avisar: faltan columnas como `MAP_VAR_ID` o la clase no se registra. Pasó con cinco KJAR de prueba, que se adaptaron con [Port.java](tools/Port.java).
2. Validar una copia de la base real con los GAV de origen, procesos activos y permisos restringidos. Se eligió `IDENTITY` por las columnas de la H2 histórica. Revisar generadores y secuencias antes de usar otro motor. No habilitar creación o actualización automática del esquema en producción.
3. Repetir la preparación con un repositorio Maven vacío, como indica Cómo retomar. La última corrida reutilizó `.local/jakarta-m2`. Faltan pruebas de contenedores, KIE Server y OSGi. Los artefactos adaptados son locales y requieren revisión antes de distribuirlos.

Las pruebas CDI usan Weld 5.1.5.Final con `weld-api` 5.0.SP3, CDI 4.0.1, Arquillian 1.7.2.Final y `arquillian-weld-embedded` 3.0.2.Final, todos artefactos oficiales. Hay que mover esas versiones juntas: con `weld-api` 3.1 Weld vuelve a buscar clases `javax`.

[prepare.sh](tools/prepare.sh) usa [ASM](tools/Port.java) para adaptar dependencias binarias seleccionadas de KIE/Drools y bibliotecas de prueba. Aísla ANTLR 4.9.2 de FEEL para permitir que Hibernate use ANTLR 4.13.2. Maven Embedder y Guice aún requieren las API antiguas de inyección y CDI en los módulos que usan KIE CI. El sufijo del fork separa los artefactos de las versiones comunitarias.

Spring Boot 3.5.16 cerró el [soporte comunitario de la serie 3.x](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/). Revisar el soporte disponible para el despliegue.
