# Usar jBPM 7.67 con Java 21 desde tu pom.xml

Para probar el motor embebido en una PC, cloná la rama privada, instalá sus
artefactos con Maven y agregá la dependencia habitual al POM de tu aplicación.
El parche conserva las coordenadas `org.jbpm:*:7.67.0.Final`. Usá una carpeta
de repositorio Maven exclusiva para que el fork y la distribución pública
puedan coexistir en la misma PC.

## 1. Preparar el entorno

Instalá Git, un JDK 21 y Maven. El entorno probado fue Temurin 21 y Apache
Maven 3.8.1. Configurá `JAVA_HOME` y verificá con `mvn -version` que Maven
esté ejecutándose con Java 21. La primera instalación necesita acceso a los
repositorios de dependencias. En una red corporativa usá los mirrors, proxy y
credenciales aprobados en tus settings de Maven. El archivo
[de ejemplo](docs/java21/maven-settings.xml) configura Maven Central y el
repositorio de JBoss usado por el padre histórico. Si tu empresa ya los sirve
desde Nexus o Artifactory, sustituí el archivo del ejemplo por tus settings.

Usá la URL del repositorio **privado** que contiene esta rama:

```sh
git clone --branch migration/java21 --single-branch URL_DEL_REPOSITORIO_PRIVADO jbpm-java21
cd jbpm-java21
git rev-parse HEAD
```

## 2. Instalar y comprobar antes de tocar tu aplicación

Desde el clon, en Bash (Linux, macOS o Git Bash):

```bash
fork_dir="$(pwd -P)"
repo="$fork_dir/.local/maven-consumidor"
settings="$fork_dir/docs/java21/maven-settings.xml"
mvn -s "$settings" "-Dmaven.repo.local=$repo" -pl jbpm-bpmn2 -am -DskipTests install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f docs/java21/consumidor/pom.xml clean test
```

En Windows PowerShell, los comandos equivalentes son:

```powershell
$forkDir = (Get-Location).Path
$repo = Join-Path $forkDir '.local/maven-consumidor'
$settings = Join-Path $forkDir 'docs/java21/maven-settings.xml'
mvn -s "$settings" "-Dmaven.repo.local=$repo" -pl jbpm-bpmn2 -am "-DskipTests" install
mvn -s "$settings" "-Dmaven.repo.local=$repo" -f docs/java21/consumidor/pom.xml clean test
```

Continuá solo si ambos comandos terminan en `BUILD SUCCESS`. El primero
instala el motor BPMN y los módulos del reactor que necesita. El segundo
ejecuta una prueba consumiendo esos artefactos desde un POM independiente.
Comprueba JavaScript, MVEL y que un proceso BPMN llegue al estado completado.
Para ejecutar además la suite del motor, repetí el primer comando sustituyendo
`-DskipTests install` por `clean test`.

## 3. Consumirlo desde tu proyecto

Para una aplicación Java con el motor embebido, agregá esta dependencia a
`<dependencies>`. Si ya tenés esta misma entrada, podés conservarla:

```xml
<dependency>
  <groupId>org.jbpm</groupId>
  <artifactId>jbpm-bpmn2</artifactId>
  <version>7.67.0.Final</version>
</dependency>
```

En la misma terminal, entrá en la carpeta de tu aplicación. Estas dos líneas
funcionan tanto en Bash como en PowerShell con las variables de arriba:

```sh
mvn -s "$settings" "-Dmaven.repo.local=$repo" dependency:tree "-Dincludes=org.jbpm:*,org.mvel:mvel2,org.openjdk.nashorn:nashorn-core"
mvn -s "$settings" "-Dmaven.repo.local=$repo" clean test
```

Verificá que el árbol incluya `jbpm-bpmn2:7.67.0.Final`,
`mvel2:2.5.2.Final` y `nashorn-core:15.7`. El árbol muestra versiones; el
origen del parche lo determinan el `install` previo desde la rama y el uso de
la misma carpeta Maven. Si un BOM de tu aplicación fija otra versión de MVEL,
alineala en su `dependencyManagement` y volvé a comprobar el árbol. Si usás un
IDE, configurá su importador Maven con JDK 21, los mismos settings y la ruta
absoluta de ese repositorio local; después recargá el proyecto.

Si tu POM usa otros módulos (por ejemplo, `jbpm-runtime-manager`), agregá su
ruta a la selección `-pl`, separada por coma, antes de instalar. Esa
ampliación requiere sus propias pruebas. Si tu aplicación solo llama a KIE
Server por REST, el motor corre en el servidor; cambiar el POM del cliente
por sí solo no actualiza ese servidor. Compará las coordenadas si encontrás
un starter Spring Boot o versiones con sufijo `-redhat-`.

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
