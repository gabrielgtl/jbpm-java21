# jBPM 7 en Java 21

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
remoto `upstream` y la rama local `migration/java21` sobre el tag comunitario
`7.67.0.Final` (`2e569bdcbe564c90167c86c5091273de629aed1b`). Es una base
provisional. Red Hat documenta que RHPAM 7.13 incorpora jBPM 7.67 con parches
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

`settings-jboss.xml` está preparado en este clon. Redirige el ID histórico al
endpoint actual de JBoss y conserva Maven Central. El endpoint histórico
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

## Registrar avances

El 15 de diciembre de 2026 verificamos `mvn -o -N validate` en Java 11 y 21
con la caché local. Los dos JDK completaron la validación del POM raíz. La
corrida de `jbpm-bpmn2 -am test` en Java 11 llegó a `jbpm-flow` y se cortó al
cumplir el límite de tres minutos durante la resolución de dependencias. La
compilación y la suite quedan pendientes. Los logs están en `.local/evidence/`
como `temurin11-validate.log`, `temurin21-validate.log` y
`java11-bpmn2-jboss.log`.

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
