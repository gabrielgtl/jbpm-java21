# jBPM 7 en Java 21
[Estado de la migración a Jakarta y Spring Boot 3](jakarta/README.md)

## Retomar el trabajo

Empezá por identificar la versión que hoy escribe en la base. Registrá la versión
y el parche de RHPAM o los GAV de los JAR de jBPM, KIE y Drools que realmente se
ejecutan (incluido cualquier sufijo `-redhat-…`), el JDK y el contenedor actual.
Con esos datos se puede fijar la revisión del fork y reproducir el despliegue de
referencia.

Si tenés el despliegue empaquetado, buscá los JAR de `jbpm-flow`, `kie-api`
y `drools-core` dentro de la aplicación o los módulos del servidor. Los
archivos `META-INF/maven/*/*/pom.properties` suelen incluir `groupId`,
`artifactId` y `version`. Registrá también la build del servidor, el proveedor
del datasource y qué componente administra las transacciones y los timers.

Este clon proviene de [kiegroup/jbpm](https://github.com/kiegroup/jbpm), con el
remoto `upstream`. La rama `migration/java21-7.74.1` parte del tag comunitario
`7.74.1.Final`, la versión que usa el proyecto consumidor (fase 0 cerrada para
la versión; falta el inventario de despliegue). Los módulos de jBPM se publican
como `7.74.1.Final-java21` y el BOM `jbpm-java21-bom` los fija para los
consumidores. La rama `migration/java21` conserva el trabajo anterior sobre
`7.67.0.Final` (`2e569bdcbe564c90167c86c5091273de629aed1b`). Red Hat documenta que RHPAM 7.13 incorpora jBPM 7.67 con parches
propios y que su matriz de JVM incluye Java 8 y 11.
[Componentes de RHPAM 7](https://access.redhat.com/articles/3463751) ·
[Configuraciones soportadas](https://access.redhat.com/kb/3405381) ·
[Repositorio Maven de Red Hat](https://access.redhat.com/maven-repository)

`upstream/7.67.x` sirve para revisar backports y usa un padre
`7.67.1-SNAPSHOT` en la revisión inspeccionada. `7.74.1.Final` sirve para
buscar correcciones concretas. El diff desde 7.67 incluye cambios en los DDL y
scripts de actualización, incluido `TimerMappingInfo`. Cualquier cambio de
base requiere comparar los mapeos y el esquema contra el despliegue real.

## Contrato de compatibilidad

- El runtime nuevo arranca contra la base existente con generación de esquema
  desactivada y un usuario de ejecución sin permisos DDL. Se preservan tablas,
  columnas, tipos, restricciones, índices, secuencias y esquemas. El diff
  estructural antes y después de las pruebas debe quedar vacío.
- El runtime nuevo puede cargar y continuar instancias y sesiones ya escritas
  por el original. Tareas humanas, variables serializadas, work items, timers,
  correlación y auditoría conservan su comportamiento. Los BPMN, reglas,
  KJAR y extensiones propios se prueban con los mismos identificadores y
  artefactos del despliegue.
- El rollback se prueba por separado. Si la versión anterior puede leer lo que
  escribió Java 21, verificar vuelta al binario anterior con el runtime nuevo
  detenido. Si la lectura inversa falla, acordar una ventana de corte y
  restauración ensayada que contemple las escrituras posteriores al corte.
  Para cada prueba se usa una copia aislada o fixtures y se evita que los dos
  runtimes lancen los mismos timers o llamadas externas.

## Fases y criterios de salida

| Fase | Trabajo | Criterio de salida |
| --- | --- | --- |
| 0. Fijar la base | Inventariar GAV, parches, runtime, servidor o framework, JDK, JVM flags, JDBC, Hibernate/JPA, JTA y Quartz. Registrar motor y versión de DB, esquema, dialecto, variante de tipos, estrategia de IDs, extensiones y KJAR. Determinar si el entregable es motor embebido, KIE Server o incluye Business Central. Si hay binarios Red Hat, cotejar sus fuentes y coordenadas exactas con el upstream. | Revisión base y conjunto de artefactos identificados. Runtime original reproducible. |
| 1. Medir el original | Correr pruebas focalizadas en su JDK y luego el reactor dentro del alcance. Guardar POM efectivo y árbol de dependencias. En el mismo motor y versión de DB que usa el despliegue, crear o restaurar una copia autorizada y representativa. Con el runtime original dejar instancias vivas, tareas pendientes, variables, trabajos y timers. Guardar el esquema y resultados esperados. | Suite de referencia con resultados y fallas conocidas. Fixture restaurable y flujo de persistencia reproducible. |
| 2. Diagnosticar Java 21 | Ejecutar en Java 21 tanto los artefactos compilados con el JDK base como la compilación con JDK 21 manteniendo inicialmente el `release` original. Probar BPMN, expresiones MVEL, reglas, generación de bytecode y carga dinámica de KJAR. Clasificar cada falla por JDK, Maven/plugins, dependencia compartida, contenedor o código. Revisar reflexión, encapsulación, ASM/ECJ, Surefire, JaCoCo y Mockito/Byte Buddy según las fallas, y usar `jdeps --jdk-internals` como complemento. | Matriz de fallas con reproducción y propietario del módulo o dependencia. Diferencia explícita entre ejecutar en Java 21 y exigir bytecode 21. |
| 3. Adaptar en cambios chicos | Resolver herramientas de build y después dependencias o código según evidencia. Revisar versiones alineadas en `kie-parent` y los BOM antes de actualizar individualmente Drools, KIE o jBPM. Mantener el nivel de bytecode actual mientras sirva al objetivo. Conservar mapeos JPA, naming, dialecto, formato serializado y API. Tratar cualquier cambio de contenedor o de `javax.*` a `jakarta.*` como decisión de alcance con pruebas propias. | Build y pruebas del alcance acordado en Java 21. Cada ajuste tiene una reproducción que lo justifica. |
| 4. Validar datos y rollback | Restaurar el fixture previo en el motor objetivo. Arrancar el nuevo runtime con generación DDL deshabilitada y probar las operaciones de la matriz de abajo. Comparar catálogo y datos antes y después. Ensayar reinicio, rollback de transacciones, reintentos y el retorno a la versión previa. | Cero diferencias de esquema, cero DDL en startup y operación, instancias históricas reanudadas y rollback documentado. |
| 5. Publicar el fork | Crear el fork en la cuenta u organización acordada, conservar `upstream`, agregar el fork como `origin` y publicar la rama por PR. Mantener compilación y pruebas en CI dentro del alcance, conservar licencia y avisos, y usar una versión propia para los artefactos publicados. Preparar release con matriz de compatibilidad y procedimiento de corte y vuelta. | Rama y CI reproducibles, artefactos identificables y criterios de fase 4 cumplidos antes de aprobar un despliegue. |

Estos comandos muestran la revisión base y localizan cambios relevantes.

```bash
git status --short --branch
git remote -v
git show --no-patch 7.67.0.Final
git diff --stat 7.67.0.Final..7.74.1.Final -- jbpm-db-scripts/src/main/resources
git grep -n 'hbm2ddl.auto' -- '*persistence.xml'
```

## Ejecutar la referencia local

En esta máquina se verificaron Eclipse Temurin 11.0.33.1 y 21.0.13.1 y
Apache Maven 3.8.1 bajo `.local/toolchains/`, con sumas publicadas. La CI del
tag usa Maven 3.8.1 y JDK 8/11. Usamos JDK 11 como referencia de laboratorio
mientras se identifica el JDK real. Maven 3.8.1 replica el entorno histórico
de esta referencia. En la fase 2 se evaluará la versión de Maven para el fork.
[CI del tag](https://github.com/kiegroup/jbpm/blob/7.67.0.Final/.github/workflows/pull_request.yml) ·
[Adoptium](https://adoptium.net/installation/ci-scripts/) ·
[Archivo de Maven](https://archive.apache.org/dist/maven/maven-3/3.8.1/binaries/) ·
[Guía de migración de Java 21](https://docs.oracle.com/en/java/javase/21/migrate/)

Ejecutá este bloque en Bash desde el clon.

```bash
set -o pipefail
mkdir -p .local/evidence
toolchains="$PWD/.local/toolchains"
maven="$toolchains/apache-maven-3.8.1/bin/mvn"
settings="$PWD/.local/settings-jboss.xml"
run_maven() (
  jdk="$1"
  shift
  export JAVA_HOME="$toolchains/$jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
  "$maven" -B -ntp -s "$settings" -Dmaven.repo.local="$PWD/.local/m2" "$@"
)

run_maven temurin11 -version
run_maven temurin21 -version
run_maven temurin11 -pl jbpm-bpmn2 -am test 2>&1 | tee ".local/evidence/java11-bpmn2-$(date +%Y%m%d-%H%M%S).log"
```

Luego repetir la misma selección con Java 21 y `clean test` para apartar los
outputs previos. Guardar el log como `java21-bpmn2.log`. En una nueva máquina
se pueden instalar esos JDK y Maven en las mismas rutas o ajustar las
variables. `.local/` está excluida localmente de Git y guarda JDK, caché y
evidencia. Mantener backups, credenciales y datos reales fuera del repo.

La extensión Takari en `.mvn/extensions.xml` y el padre externo `kie-parent`
cargan antes del reactor. Los fallos de resolución se investigan en repositorios
y settings antes de tocar POMs. Para un despliegue productizado, usar los
repositorios y artefactos que corresponden a sus coordenadas.

`settings-jboss.xml` está preparado en este clon. Consulta Maven Central
primero y redirige el ID histórico al endpoint actual de JBoss. El endpoint histórico
agotó el tiempo de espera y Central por sí solo carece de dependencias de
JDocBook y PressGang que el padre carga como extensión. En otro clon, guardá
este contenido en `.local/settings-jboss.xml`.

```xml
<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0">
  <mirrors>
    <mirror>
      <id>jboss-public</id>
      <mirrorOf>jboss-public-repository-group</mirrorOf>
      <url>https://repository.jboss.org/nexus/repository/public/</url>
    </mirror>
  </mirrors>
  <profiles>
    <profile>
      <id>central-first</id>
      <repositories>
        <repository>
          <id>central</id>
          <url>https://repo.maven.apache.org/maven2</url>
        </repository>
      </repositories>
      <pluginRepositories>
        <pluginRepository>
          <id>central</id>
          <url>https://repo.maven.apache.org/maven2</url>
        </pluginRepository>
      </pluginRepositories>
    </profile>
  </profiles>
  <activeProfiles>
    <activeProfile>central-first</activeProfile>
  </activeProfiles>
</settings>
```

## Superficie de persistencia

| Área | Dónde mirar | Prueba sobre el fixture anterior |
| --- | --- | --- |
| DDL y mapeos | `jbpm-db-scripts`, `persistence.xml`, mapeos ORM y configuración efectiva del servidor | Capturar catálogo antes y después, verificar permisos y registrar DDL. Las pruebas originales `DDLScriptsTest` y `UpgradeScriptsTest` corren solo sobre bases descartables. |
| Proceso, sesión y trabajos | `jbpm-persistence/jbpm-persistence-jpa`, `jbpm-flow`, Drools JPA, marshalling de KIE y `jbpm-runtime-manager` | Reiniciar y reanudar un proceso en espera, leer variables históricas, señalizar, completar work items y verificar rollback. Partir de `JpaBasedPersistenceTest`, `VariablePersistenceStrategyTest`, `WorkItemPersistenceTest` y `PersistenceRuntimeManagerTest`. |
| Tareas humanas y consultas | `jbpm-human-task/jbpm-human-task-jpa`, `jbpm-query-jpa`, servicios y API del despliegue | Consultar una tarea histórica, reclamarla, completarla y verificar roles, IDs y datos. |
| Timers y auditoría | `jbpm-runtime-manager`, almacenamiento del timer efectivo, `jbpm-audit` | Recuperar un timer previo tras el arranque y comprobar que dispara una sola vez. Verificar continuidad de auditoría y consultas históricas. |
| Integraciones | KJAR, handlers, API REST o cliente embebido y servicios consumidos | Ejecutar un flujo de negocio representativo con sus reglas y extensiones, y comprobar resultados y efectos externos controlados. |

Varios perfiles de test del tag usan `hibernate.hbm2ddl.auto=create` o
`update`. Para la copia representativa, definir configuración propia con
generación JPA deshabilitada y verificar el valor efectivo de Hibernate
(`none` o `validate` si se usa como comprobación). Complementar con el
usuario sin permisos DDL y la comparación de catálogo, que también cubren
mecanismos externos al ORM.

## Spring Boot después de Java 21

El `kie-parent` comunitario de 7.67.0.Final declara Spring Boot 2.4.9,
Spring Framework 5.3.14 e Hibernate ORM 5.3.20.Final. Los starters
`jbpm-spring-boot-starter-basic` y `kie-server-spring-boot-starter-jbpm`
pertenecen al repositorio `droolsjbpm-integration`, en `kie-spring-boot`. La
versión efectiva del despliegue se confirma con su POM y sus JAR.
[POM de KIE](https://repo.maven.apache.org/maven2/org/kie/kie-parent/7.67.0.Final/kie-parent-7.67.0.Final.pom) ·
[POM de la integración](https://repo.maven.apache.org/maven2/org/kie/kie-spring-boot/7.67.0.Final/kie-spring-boot-7.67.0.Final.pom)

Spring Boot 4.x admite Java 21. Una línea 4.x con soporte vigente es candidata
para la aplicación, según sus dependencias. Spring Boot 3 ya introdujo el
cambio a `jakarta.*` para las APIs de Jakarta EE. Spring Boot 3.5 puede servir
de paso intermedio en una migración existente, con soporte OSS ya finalizado.
[Requisitos de Spring Boot](https://docs.spring.io/spring-boot/system-requirements.html) ·
[Guía de Spring Boot 3](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-3.0-Migration-Guide#jakarta-ee) ·
[Fin del soporte OSS de 3.5](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/)

- **Aplicación que llama a KIE Server por REST.** Probar la aplicación con el
  Spring Boot nuevo contra el contrato HTTP existente. Validar autenticación,
  JSON, errores, reintentos y los endpoints de procesos y tareas. Si usa el
  cliente Java de KIE, revisar sus dependencias transitivas en la aplicación.
- **jBPM embebido o KIE Server alojado en Spring Boot.** Hacer una prueba de
  arranque específica con los starters, Drools JPA, Hibernate, el gestor JTA
  y el driver del despliegue. El motor 7.67 importa `javax.persistence` y
  `javax.transaction`. Un port a Jakarta debe preservar mapeos, consultas,
  transacciones, formatos persistidos e integración de timers. Repetir la
  matriz de compatibilidad con datos históricos y comprobar cero DDL antes
  de adoptar esa versión.

La evaluación de Spring Boot empieza con el resultado de la fase 4 de Java 21
y el modo de despliegue confirmado. Primero probar un proceso persistido y su
reanudación con la integración propuesta, después repetir la suite acordada.

## Registrar avances

El 15 de diciembre de 2026 verificamos `mvn -o -N validate` en Java 11 y 21
con la caché local. Los dos JDK completaron la validación del POM raíz. La
corrida de `jbpm-bpmn2 -am test` en Java 11 llegó a `jbpm-flow` y se cortó al
cumplir el límite de tres minutos durante la resolución de dependencias. La
compilación y la suite quedan pendientes. Los logs están en `.local/evidence/`
como `temurin11-validate.log`, `temurin21-validate.log` y
`java11-bpmn2-jboss.log`.

El 20 de diciembre de 2026, sobre `4160d19b8` con los cambios locales de
MVEL 2.5.2.Final, Nashorn 15.7 y la comparación de valores en
`RuleSetInstanceTest`, pasaron 23 pruebas en Temurin 21 y las mismas 23 en
Temurin 11 con Maven 3.8.1. Fueron 18 de Flow, dos de Flow Builder que
ejecutan JavaScript y tres variantes de la tarea BPMN con script Java
(en memoria, con persistencia y con persistencia y bloqueo). Se usó la
base de pruebas local. Los datos históricos del despliegue siguen pendientes.

Para reproducir desde el clon con la función anterior y la caché preparada:

```bash
seleccion='WorkItemTest,WidMVELEvaluatorTest,RuleSetInstanceTest,JavaScriptActionBuilderTest,JavaScriptReturnValueConstraintEvaluatorBuilderTest,StandaloneBPMNProcessTest#testScriptTask*'
for jdk in 21 11; do
  run_maven "temurin$jdk" -o -pl jbpm-bpmn2 -am "-Dtest=$seleccion" \
    -Dsurefire.failIfNoSpecifiedTests=false test 2>&1 | tee ".local/evidence/java$jdk-bpmn-script-matrix.log"
done
```

Narayana requiere un puerto local para inicializar el datasource de pruebas.
El asterisco selecciona los tres casos parametrizados de Surefire. Con el
nombre exacto del método, Surefire 2.22.1 informa cero casos BPMN.
En esa revisión el perfil Maven de Nashorn se activaba según el JDK que
ejecuta Maven. Hoy el perfil `standalone-nashorn` ya no existe: Nashorn es una
dependencia fija de `jbpm-flow` y el comando siguiente no necesita `-P`. Para
empaquetar Flow y Flow Builder con Java 11 y ejecutar JavaScript en Java 21,
activamos el perfil explícitamente. En el árbol de comprobación con el mismo
parche, ejecutamos este comando con `JAVA_HOME` apuntando a Temurin 11,
`project` apuntando al clon principal y Maven 3.8.1:

```bash
mvn -B -ntp -s "$project/.local/settings-jboss.xml" -Dmaven.repo.local="$project/.local/m2" \
  -Pstandalone-nashorn -Djvm="$project/.local/toolchains/temurin21/bin/java" \
  -pl jbpm-flow-builder -am clean package \
  -Dtest='JavaScriptActionBuilderTest,JavaScriptReturnValueConstraintEvaluatorBuilderTest,WidMVELEvaluatorTest,RuleSetInstanceTest' \
  -Dsurefire.failIfNoSpecifiedTests=false
```

Las 16 pruebas pasaron con JVM de tests 21.0.13.1. Después de empaquetar
repetimos las cuatro clases con JUnitCore en esa JVM, sustituyendo los
directorios de clases del reactor por sus JAR de producción y de pruebas en
el classpath de Surefire. Pasaron las mismas 16 pruebas. El despliegue debe
incluir Nashorn y sus dependencias de runtime. Evidencia local en
`.local/evidence/build11-test21-online-dec20.log` y
`.local/evidence/java21-packaged-jars-dec20.log`.

En el clon principal, `run_maven temurin21 -pl jbpm-bpmn2 -am clean test`
completó los 10 proyectos del reactor en 7 min 33 s. Surefire contabilizó
1.568 casos, de los cuales pasaron 1.500 y se omitieron 68, con cero fallos
y cero errores. El módulo BPMN2 aportó 1.103 casos, incluidos 58 omitidos.
La corrida incluye las dependencias del reactor de BPMN2, entre ellas Flow,
Flow Builder, persistencia JPA, consultas y auditoría. Evidencia local en
`.local/evidence/java21-full-bpmn2-dec20-online.log`.

**Reanudación y vuelta atrás en H2 1.4.197 (20 de diciembre de 2026).**
Compilamos el tag comunitario original `7.67.0.Final` con Temurin 11.
Tres JVM independientes usaron la misma base en disco y la sesión persistida
1. El original dejó la instancia 1 esperando una señal con una variable de
texto aleatoria. La rama migrada en Temurin 21 recuperó el ID y la variable,
completó esa instancia y dejó la instancia 2 en espera con otro valor. El
original en Java 11 recuperó y completó la instancia 2. En ambas lecturas se
envió la señal dos veces y se observó una sola finalización.

Solo la preparación inicial usó creación de esquema. En las dos reanudaciones
Hibernate usó `hibernate.hbm2ddl.auto=none` y el datasource operó con un
usuario con permisos de lectura y escritura de filas sobre las nueve tablas.
La comparación de `SCRIPT NODATA NOSETTINGS` en los tres puntos dio resultados
idénticos al omitir comentarios de conteo y normalizar el cursor de las
secuencias. Para repetir localmente, ejecutar `python3 run.py` desde
`.local/history-lab/`. Cada corrida crea una base nueva. Los logs y catálogos
verificados están en `.local/history-lab/trial-y3vtzhlb/`. El alcance es un
proceso de señal con variable de texto en H2. La validación del despliegue
real requiere sus versiones, modelo, motor de base y copia representativa.

**Rebase a 7.74.1.Final y versión propia (22 de diciembre de 2026).** El
proyecto consumidor usa `7.74.1.Final`, así que la rama
`migration/java21-7.74.1` parte de ese tag con los dos commits de migración
aplicados sin conflictos. 7.74.1 sigue trayendo MVEL 2.4.15.Final, por lo que
el override a 2.5.2.Final sigue siendo necesario. Con JDK 21.0.9 y Maven 3.8.1,
`-pl jbpm-bpmn2 -am clean test` contabilizó 1.577 casos, 68 omitidos y dos
fallos en `BPMN2XMLTest`. Esos dos fallos comparan el mensaje del parser XML en
inglés y el sistema estaba en español; con
`JAVA_TOOL_OPTIONS="-Duser.language=en -Duser.country=US"` pasan.

Con Maven 3.9.12 el build se corta en `jbpm-flow` porque la regla
`no-managed-deps` (EnforceManagedDepsRule, configurada por `kie-parent`) no
reconoce la gestión de `nashorn-core`. Con Maven 3.8.1 la misma fase pasa.
Esta restricción y la del locale quedaron resueltas ese mismo día (ver abajo).

Después los módulos pasaron a `7.74.1.Final-java21`. El pom raíz declara su
versión y fija con `${project.version}` los 101 artefactos del reactor que
gestiona `jbpm-bom`, por encima de los imports de BOM. Drools y KIE siguen en
`7.74.1.Final`. El BOM `jbpm-java21-bom` no tiene padre y se instala aparte
con `-f`: dentro del reactor, `enforce-plugin-versions` falla en el pom raíz.
La misma selección con `clean install` y locale en inglés pasó sin fallos
(1.577 casos, 68 omitidos). El consumidor de `docs/java21/consumidor`, que
importa el BOM y declara `jbpm-bpmn2` sin versión, pasó su prueba, y su
`dependency:tree` solo muestra `org.jbpm:*:7.74.1.Final-java21`, sin JAR de
jBPM de Maven Central.

**Reactor completo y reanudación en 7.74.1 (22 de diciembre de 2026).** Con
JDK 21.0.9, Maven 3.9.12 y el sistema en español, sobre `2f036b0a8` más estos
cambios:

- Nashorn (`jbpm-flow`) y `jakarta.activation-api` (`jbpm-human-task-core`)
  pasan de perfiles por JDK a dependencias fijas. Así `no-managed-deps` las
  acepta en Maven 3.9.
- `WidInfo` tolera `AnnotationTypeMismatchException`, que javac lanza desde
  JDK 17 al leer el valor por defecto de `@Wid.serviceInfo`.
- Los tests CDI abren `java.base/java.lang` para Weld 3.1. Una aplicación con
  Weld fuera de un servidor necesita el mismo flag.
- Los tests ya no dependen del idioma del parser XML, de `Field.modifiers` ni
  de un puerto SMTP al azar.

Los últimos reportes de los 35 módulos con pruebas ejecutadas suman 4.407
casos, 123 omitidos, sin fallos ni errores. Son de varias corridas por módulo
del mismo día, no de una sola corrida del reactor. Incluyen BPMN2 (1.103 casos,
58 omitidos) y `jbpm-test-coverage` (548 casos, 24 omitidos), que requiere
`-Dintegration-tests -DskipTests=false`. No se ejecutaron
`jbpm-executor-ejb`, `jbpm-services-ejb-impl`, `jbpm-services-ejb-client` ni
`jbpm-container-test`: el tag los trae desactivados o necesitan un servidor de
aplicaciones.

La prueba de [reanudación y vuelta atrás](docs/java21/reanudacion/README.md)
pasó con los artefactos finales: original en Java 11, fork en Java 21 y
original otra vez. Señal, tarea humana y timer terminaron una sola vez en cada
cruce, y el esquema quedó idéntico con un usuario sin permisos DDL. Evidencia
en `.local/evidence/dec22-*.log` y `.local/reanudacion/trial-RNM95p/`.

Siguiente paso: completar el inventario de la fase 0 (motor de base, servidor,
JTA, Quartz, KJAR) y repetir la fase 4 con una copia de la base real.

**Análisis de compatibilidad (24 de diciembre de 2026).** Sobre `4f2bbe215`,
con Maven 3.9.12, JBR 21.0.9 y Temurin 21.0.13.1, revisamos el reactor
completo contra Java 21: una compilación de diagnóstico con `release 21`, un
escaneo de las referencias al JDK de jBPM y de sus 240 JAR de terceros, y
pruebas de XStream, CLDR, charset y JAXB. El estado, las decisiones
pendientes y el plan por etapas quedaron en el
[plan de compatibilidad](docs/java21/PLAN-COMPATIBILIDAD.md). Cambios:

- `JAASUserGroupCallbackImpl` lanzaba `NoClassDefFoundError` en Java 14+
  porque usaba `java.security.acl.Group`. Ahora busca la interfaz por nombre;
  lo cubre `JAASUserGroupCallbackImplTest`.
- El pom raíz gestiona `org.ow2.asm:asm` en 7.3.1, la versión contra la que
  se compiló Nashorn 15.7.
- La guía de setup documenta `jaxb-runtime` 2.3.6 y los `--add-opens` de
  XStream, y el consumidor de ejemplo los comprueba.

El reactor completo se ejecutó en una sola corrida con este comando:

```bash
mvn -B -ntp -s docs/java21/maven-settings.xml -Dmaven.repo.local="$PWD/.local/m2" \
  -fae -Dmaven.test.failure.ignore=true -Dintegration-tests test
```

En JBR, sobre `4f2bbe215`, contabilizó 4.407 casos en 35 módulos, 123
omitidos, sin fallos ni errores, en 1 h 16 min. Con los cambios, un
`clean install` en JBR ejecutó las pruebas de 34 módulos: 3.861 casos, 100
omitidos, sin fallos ni errores, es decir, los mismos más los dos de JAAS y
sin `jbpm-test-coverage`, que requiere `-Dintegration-tests`. La misma suite
en Temurin 21.0.13.1 se cortó en `jbpm-runtime-manager` porque otro build en
la carpeta borró `jbpm-flow/target/`, y queda por repetir. El
consumidor de ejemplo falla sin `jaxb-runtime` ni los flags y pasa con ellos,
y la prueba de reanudación pasó con el fork en Temurin 21.0.13.1. Evidencia en
`.local/evidence/dec24-*`, `.local/evidence/dec24-probes/` y
`.local/reanudacion/trial-M2cii8/`.

Siguiente paso: la etapa 1 del plan, el inventario del runtime original, que
decide charset, formatos de fecha, roles JAAS y contenedor.

En cada sesión registrar fecha, commit, variante de runtime probada, versión
de JDK y Maven, comando, resultado, ruta local de evidencia y siguiente paso.
Abrir cambios chicos por hallazgo al empezar la fase 3. Si el primer release
requiere KIE Server o Business Central, incorporar sus repositorios y pruebas
de despliegue a partir del inventario de fase 0.

Una vez creado el fork, ejecutá los comandos desde la rama a publicar.
Verificá con `git remote -v` que `origin` apunta al fork acordado y que
`upstream` sigue apuntando a `kiegroup/jbpm`.

```bash
git remote add origin URL_DEL_FORK
git push -u origin HEAD
```
