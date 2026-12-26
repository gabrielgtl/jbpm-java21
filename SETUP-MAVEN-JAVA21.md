# Usar jBPM 7.74.1 con Java 21 desde tu pom.xml

> Esta guía describe la versión `javax` (`7.74.1.Final-java21`), que se instala
> desde la rama `migration/java21-7.74.1`. En la rama `migration/java21-jakarta`
> la versión es `7.74.1.Final-java21-jakarta` y hay que ejecutar primero
> `jakarta/tools/prepare.sh`: seguí [jakarta/README.md](jakarta/README.md).

Para probar el motor embebido en una PC, cloná la rama privada, instalá sus
artefactos con Maven e importá su BOM en el POM de tu aplicación. El fork
parte del tag comunitario `7.74.1.Final` y publica los módulos de jBPM como
`org.jbpm:*:7.74.1.Final-java21`, así no se confunden con los JAR de Maven
Central. Drools y KIE siguen en `7.74.1.Final` desde Central.

## 1. Preparar el entorno

Instalá Git, un JDK 21 y Maven. El reactor completo se probó con JDK 21 y
Apache Maven 3.9.12, y la selección de BPMN2 también con Maven 3.8.1.
Configurá `JAVA_HOME` y verificá con
`mvn -version` que Maven esté ejecutándose con Java 21. La primera instalación necesita acceso a los
repositorios de dependencias. En una red corporativa usá los mirrors, proxy y
credenciales aprobados en tus settings de Maven. El archivo
[de ejemplo](docs/java21/maven-settings.xml) configura Maven Central y el
repositorio de JBoss usado por el padre histórico. Si tu empresa ya los sirve
desde Nexus o Artifactory, sustituí el archivo del ejemplo por tus settings.

Usá la URL del repositorio **privado** que contiene esta rama:

```sh
git clone --branch migration/java21-7.74.1 --single-branch URL_DEL_REPOSITORIO_PRIVADO jbpm-java21
cd jbpm-java21
git rev-parse HEAD
```

## 2. Instalar y comprobar antes de tocar tu aplicación

Desde el clon, en Bash (Linux, macOS o Git Bash):

```bash
fork_dir="$(pwd -P)"
repo="$fork_dir/.local/maven-consumidor"
settings="$fork_dir/docs/java21/maven-settings.xml"
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f jbpm-java21-bom/pom.xml install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -pl jbpm-bpmn2 -am -DskipTests install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f docs/java21/consumidor/pom.xml clean test
```

En Windows PowerShell, los comandos equivalentes son:

```powershell
$forkDir = (Get-Location).Path
$repo = Join-Path $forkDir '.local/maven-consumidor'
$settings = Join-Path $forkDir 'docs/java21/maven-settings.xml'
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f jbpm-java21-bom/pom.xml install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -pl jbpm-bpmn2 -am "-DskipTests" install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f docs/java21/consumidor/pom.xml clean test
```

Continuá solo si los tres comandos terminan en `BUILD SUCCESS`. El primero
instala el BOM del fork y el segundo, el motor BPMN y los módulos del reactor
que necesita. El tercero ejecuta una prueba consumiendo esos artefactos desde
un POM independiente. Comprueba JavaScript, MVEL, que un proceso BPMN llegue
al estado completado, que se lea un descriptor de despliegue con JAXB y que
XStream conserve tipos del JDK con los flags de la sección 3.
Para ejecutar además la suite del motor, repetí el primer comando sustituyendo
`-DskipTests install` por `clean test`.

## 3. Consumirlo desde tu proyecto

Para una aplicación Java con el motor embebido, importá el BOM del fork en
`<dependencyManagement>`, **antes** de `kie-bom`, `jbpm-bom` o cualquier BOM
que ya fije versiones de jBPM, y declará los módulos de jBPM sin versión:

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.jbpm</groupId>
      <artifactId>jbpm-java21-bom</artifactId>
      <version>7.74.1.Final-java21</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
    <!-- después, el kie-bom u otros BOM que ya uses -->
  </dependencies>
</dependencyManagement>

<dependencies>
  <dependency>
    <groupId>org.jbpm</groupId>
    <artifactId>jbpm-bpmn2</artifactId>
  </dependency>
</dependencies>
```

El BOM no tiene padre: solo fija los módulos de jBPM y no altera las demás
versiones de tu aplicación.

En la misma terminal, entrá en la carpeta de tu aplicación. Estas dos líneas
funcionan tanto en Bash como en PowerShell con las variables de arriba:

```sh
mvn -s "$settings" "-Dmaven.repo.local=$repo" dependency:tree "-Dincludes=org.jbpm:*,org.mvel:mvel2,org.openjdk.nashorn:nashorn-core"
mvn -s "$settings" "-Dmaven.repo.local=$repo" clean test
```

Verificá que todos los `org.jbpm:*` del árbol estén en `7.74.1.Final-java21`,
sin ningún `org.jbpm:*:7.74.1.Final` mezclado, y que aparezcan
`mvel2:2.5.2.Final` y `nashorn-core:15.7`. Si un BOM de tu aplicación fija otra versión de MVEL,
alineala en su `dependencyManagement` y volvé a comprobar el árbol. Si usás un
IDE, configurá su importador Maven con JDK 21, los mismos settings y la ruta
absoluta de ese repositorio local; después recargá el proyecto.

Si tu POM usa otros módulos (por ejemplo, `jbpm-runtime-manager`), agregá su
ruta a la selección `-pl`, separada por coma, antes de instalar. Esa
ampliación requiere sus propias pruebas. Si tu aplicación solo llama a KIE
Server por REST, el motor corre en el servidor; cambiar el POM del cliente
por sí solo no actualiza ese servidor. Compará las coordenadas si encontrás
un starter Spring Boot o versiones con sufijo `-redhat-`.

Si tu aplicación usa los servicios CDI de jBPM (`jbpm-services-cdi`,
`jbpm-executor-cdi`) con Weld 3.1 fuera de un servidor de aplicaciones,
arrancá la JVM con `--add-opens java.base/java.lang=ALL-UNNAMED`. Weld abre
`ClassLoader.defineClass` por reflexión y Java 16+ lo bloquea por defecto.

### Requisitos de runtime en Java 21

Java 11 sacó del JDK la implementación de JAXB y Java 17 cerró la reflexión
sobre sus clases internas. Para que el motor se comporte como en Java 8 u 11:

- **JAXB.** `kie-internal` lee con JAXB el `kie-deployment-descriptor.xml` de
  cada KJAR, y los handlers REST y WebService también lo usan. Según el
  módulo, jBPM trae solo la API (`jbpm-runtime-manager`, `jbpm-kie-services`)
  o ninguna de las dos partes (`jbpm-flow`, `jbpm-bpmn2`). Agregá la
  implementación, que trae también la API y activation, en la misma versión
  que usa la suite del fork:

  ```xml
  <dependency>
    <groupId>org.glassfish.jaxb</groupId>
    <artifactId>jaxb-runtime</artifactId>
    <version>2.3.6</version>
    <scope>runtime</scope>
  </dependency>
  ```

  Sin ella, leer un descriptor falla con `NoClassDefFoundError:
  javax/xml/bind/JAXBContext` o, si el módulo trae la API, con
  `Implementation of JAXB-API has not been found`. Si la aplicación corre en
  un servidor que ya provee JAXB, no la empaquetes. El handler WebService de
  `jbpm-workitems-bpmn2` necesita además `org.glassfish.jaxb:jaxb-xjc:2.3.6`
  y un JDK completo: el cliente dinámico de CXF genera y compila clases en
  runtime.
- **XStream.** jBPM serializa con XStream los eventos de auditoría por JMS,
  los valores de variables `Object` en definiciones y las unidades de
  `DeploymentStore`. En Java 21, sin estos flags, XStream no escribe ni lee
  `TreeMap`, `TreeSet`, `Properties`, `TimeZone`, `List.of`, `Arrays.asList`
  ni las vistas de `Collections`, que Java 11 sí procesaba. Con ellos procesa
  los mismos tipos que Java 11 y cada versión lee lo que escribe la otra:

  ```text
  --add-opens java.base/java.lang=ALL-UNNAMED
  --add-opens java.base/java.util=ALL-UNNAMED
  --add-opens java.base/java.util.concurrent=ALL-UNNAMED
  --add-opens java.base/sun.util.calendar=ALL-UNNAMED
  ```

  El XML coincide byte a byte salvo en `TimeZone`: XStream guarda la tabla
  interna del JDK que lo escribe, así que el valor leído da los mismos
  offsets pero no es `equals` al `TimeZone` de otra build. El de `java.lang`
  también cubre a Weld.
- **Código propio que use la API de Nashorn.** Sus clases pasan de
  `jdk.nashorn.api.scripting` a `org.openjdk.nashorn.api.scripting`. Los
  scripts de los BPMN no cambian.

`docs/java21/consumidor` comprueba los dos primeros puntos, y su POM muestra
cómo declararlos. El estado
completo y las decisiones pendientes están en el
[plan de compatibilidad](docs/java21/PLAN-COMPATIBILIDAD.md).

## 4. Probar un proceso propio y volver al setup anterior

En una copia de la base, dejá una instancia pendiente con la versión que usás
hoy. Anotá su ID y el valor de una variable, y detené la aplicación. Iniciá
tu versión de prueba en Java 21 sobre esa copia con generación de esquema
desactivada. Recuperá la instancia por ID, verificá el valor y completá el
paso pendiente. Compará el esquema y los efectos del proceso. Para volver al
setup original de desarrollo, recuperá el POM y el JDK anteriores y la
configuración Maven habitual. Para repetir la prueba de datos desde cero,
restaurá la copia inicial de la base.

El procedimiento instala dependencias en una PC. Para CI o distribución a
otros equipos, cada entorno puede repetir el build desde el mismo commit.
Una publicación en un registro Maven interno debe usar una versión propia del
fork. Los resultados del motor y del ensayo de persistencia figuran en la
[guía de migración](MIGRACION-JAVA21.md).
