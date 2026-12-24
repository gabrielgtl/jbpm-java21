# Prueba de reanudación y vuelta atrás

Comprueba que el fork `7.74.1.Final-java21` en Java 21 continúa lo que dejó
jBPM `7.74.1.Final` original, y que el original puede volver a continuar lo
que dejó el fork. Son tres JVM sobre la misma base H2 en disco:

| Paso | Runtime | Qué hace |
| --- | --- | --- |
| 1 `prepare` | Original, JDK 11 | Crea el esquema como `sa` (`hbm2ddl=create`), crea el usuario `APP` con permisos de filas (SELECT, INSERT, UPDATE, DELETE) e inicia tres procesos |
| 2 `resume` | Fork, JDK 21 | Como `APP` y con `hbm2ddl=none`: termina los tres procesos del paso 1 e inicia otros tres |
| 3 `resume` | Original, JDK 11 | Igual que el paso 2, sobre lo que dejó el fork |

Los procesos están en `src/main/resources`:

- `lab.signal` espera la señal `go`. La prueba lee la variable `token` de la
  instancia recuperada, envía la señal dos veces y exige una sola finalización.
- `lab.task` tiene una tarea humana asignada a `john`. La prueba la busca,
  la inicia y la completa.
- `lab.timer` espera 20 segundos. El timer lo programa un runtime y debe
  disparar una sola vez en el siguiente.

Al final de cada paso se guarda `SCRIPT NODATA NOSETTINGS`. El script compara
los tres esquemas sin los comentarios de conteo y sin el cursor de las
secuencias, y falla si difieren. También falla si el classpath del fork
contiene JAR de jBPM de Maven Central, o el del original contiene JAR del fork.

## Ejecutar

Antes hay que instalar el fork en el repositorio local (`-pl jbpm-test -am install`
como mínimo). Desde el clon, con `JAVA_HOME` en un JDK 21:

```bash
docs/java21/reanudacion/run.sh
```

Con `LAB_DB=postgresql` usa un PostgreSQL temporal con el DDL oficial en lugar
de H2. Necesita `initdb`, `pg_ctl`, `psql` y `pg_dump` en el `PATH`.

Las variables `JDK_ORIGINAL`, `JDK_FORK`, `MVN`, `SETTINGS`, `REPO` y `LAB_DIR`
están descritas al principio de `run.sh`. Cada corrida crea una carpeta
`trial-*` nueva en `.local/reanudacion/`, con los logs, los classpath, la
base y los esquemas. Termina con `ALL STEPS OK` y código de salida 0.

## Alcance

Es una base H2 1.4.197, o un PostgreSQL vacío, con un proceso de cada tipo, la estrategia singleton y
el servicio de timers por defecto. No reemplaza la prueba con el motor de base
de datos, los procesos, los KJAR y la configuración del despliegue real
(Quartz, servidor, gestor JTA), descrita en la fase 4 de `MIGRACION-JAVA21.md`.
