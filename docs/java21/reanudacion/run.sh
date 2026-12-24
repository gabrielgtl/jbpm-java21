#!/usr/bin/env bash
# Resume/rollback lab: original jBPM 7.74.1.Final (Java 11) -> fork 7.74.1.Final-java21 (Java 21)
# -> original again, three JVMs over one H2 file database. See README.md next to this script.
#
# Environment (defaults match the clone's .local/ layout):
#   JDK_ORIGINAL  JDK that runs the community release      (.local/toolchains/temurin11)
#   JDK_FORK      JDK that runs the fork                    ($JAVA_HOME)
#   MVN           Maven used to compute both classpaths     (.local/toolchains/apache-maven-3.8.1/bin/mvn)
#   SETTINGS      Maven settings                            (docs/java21/maven-settings.xml)
#   REPO          local Maven repository holding the fork   (.local/m2)
#   LAB_DB        h2 or postgresql, which needs initdb, pg_ctl, psql and pg_dump in PATH (h2)
#   LAB_DIR       where trial-* folders are created         (.local/reanudacion)
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../../.." && pwd)"
JDK_ORIGINAL="${JDK_ORIGINAL:-$root/.local/toolchains/temurin11}"
JDK_FORK="${JDK_FORK:-${JAVA_HOME:?set JAVA_HOME or JDK_FORK to a JDK 21}}"
MVN="${MVN:-$root/.local/toolchains/apache-maven-3.8.1/bin/mvn}"
SETTINGS="${SETTINGS:-$root/docs/java21/maven-settings.xml}"
REPO="${REPO:-$root/.local/m2}"
LAB_DIR="${LAB_DIR:-$root/.local/reanudacion}"

mkdir -p "$LAB_DIR"
work="$(mktemp -d "$LAB_DIR/trial-XXXXXX")"
echo "trial: $work"

classpath() {
  "$MVN" -q -B -ntp -s "$SETTINGS" "-Dmaven.repo.local=$REPO" -f "$here/pom.xml" \
    dependency:build-classpath "-Djbpm.version=$1" "-Dmdep.outputFile=$2"
}
classpath 7.74.1.Final "$work/cp-original.txt"
if [[ "${JAKARTA:-0}" == 1 ]]; then
  boot="$root/jakarta/lab"
  "$MVN" -q -B -ntp -s "$SETTINGS" "-Dmaven.repo.local=$REPO" -f "$boot/pom.xml" \
    org.apache.maven.plugins:maven-dependency-plugin:3.1.1:build-classpath "-Dmdep.outputFile=$work/cp-fork.txt"
  if tr ':' '\n' < "$work/cp-fork.txt" | grep -E '/(javax[.]persistence-api-.*|hibernate-core-5.*|drools-persistence-(jpa|api)-7[.]74[.]1[.]Final|jbpm-[^/]+-java21)[.]jar$'; then
    echo "FAIL: legacy persistence in the Boot 3 classpath"; exit 1
  fi
else
  classpath 7.74.1.Final-java21 "$work/cp-fork.txt"
fi

# Each variant must see only its own jBPM jars.
if tr ':' '\n' < "$work/cp-fork.txt" | grep -E '/org/jbpm/.*-7\.74\.1\.Final\.jar$'; then
  echo "FAIL: fork classpath contains community jBPM jars"; exit 1
fi
if tr ':' '\n' < "$work/cp-original.txt" | grep -E 'Final-java21'; then
  echo "FAIL: original classpath contains fork jars"; exit 1
fi

mkdir -p "$work/classes" "$work/run"
"$JDK_FORK/bin/javac" --release 11 -nowarn -cp "$(cat "$work/cp-original.txt")" -d "$work/classes" \
  "$here/src/main/java/lab/Lab.java"
cp "$here"/src/main/resources/* "$work/classes/"

if [[ "${JAKARTA:-0}" == 1 ]]; then
  mkdir "$work/boot"
  # Compile identical checks against the two incompatible persistence APIs.
  sed -e 's/import javax.persistence/import jakarta.persistence/' \
      -e 's/org.hibernate.dialect.H2Dialect/org.hibernate.community.dialect.H2LegacyDialect/' \
      -e 's/org.hibernate.dialect.PostgreSQL95Dialect/org.hibernate.dialect.PostgreSQLDialect/' \
      "$here/src/main/java/lab/Lab.java" > "$work/Lab.java"
  "$JDK_FORK/bin/javac" --release 21 -proc:none -cp "$(cat "$work/cp-fork.txt")" \
      -d "$work/boot" "$work/Lab.java" "$boot/BootLab.java"
  cp "$here"/src/main/resources/* "$work/boot/"
fi

lab_opts=()
if [[ "${LAB_DB:-h2}" == postgresql ]]; then
  # Throwaway server with the schema shipped by jBPM. APP owns no object and cannot run DDL.
  port="$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])')"
  export PGPASSWORD=sasa
  initdb -D "$work/pg" -U sa -A scram-sha-256 --pwfile=<(echo sasa) > "$work/pg.log"
  trap 'pg_ctl -D "$work/pg" -m fast stop >> "$work/pg.log"' EXIT
  pg_ctl -w -D "$work/pg" -l "$work/pg-server.log" -o "-c listen_addresses=127.0.0.1 -p $port -k $work" start >> "$work/pg.log"
  pg=(-h 127.0.0.1 -p "$port" -U sa)
  createdb "${pg[@]}" lab
  psql "${pg[@]}" -q -v ON_ERROR_STOP=1 -d lab \
    -f "$root/jbpm-db-scripts/src/main/resources/db/ddl-scripts/postgresql/postgresql-jbpm-schema.sql" \
    -c "CREATE USER app PASSWORD 'app'" \
    -c "GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO app" \
    -c "GRANT USAGE ON ALL SEQUENCES IN SCHEMA public TO app"
  lab_opts=("-Dlab.pg.port=$port")
fi

dump() {
  [[ "${LAB_DB:-h2}" != postgresql ]] || pg_dump "${pg[@]}" --schema-only lab | grep -vE '^\\(un)?restrict ' > "$work/run/schema-$1.sql"
}

step() {  # jdk classpath-file step label [classes] [main]
  echo "=== $4"
  (cd "$work" && "$1/bin/java" ${lab_opts[@]+"${lab_opts[@]}"} -cp "$work/${5:-classes}:$(cat "$2")" "${6:-lab.Lab}" "$3" "$work/run" "$4") 2>&1 | tee "$work/$4.log"
  dump "$4"
}
step "$JDK_ORIGINAL" "$work/cp-original.txt" prepare original-java11
if [[ "${JAKARTA:-0}" == 1 ]]; then
  step "$JDK_FORK" "$work/cp-fork.txt" resume fork-java21 boot lab.BootLab
else
  step "$JDK_FORK" "$work/cp-fork.txt" resume fork-java21
fi
step "$JDK_ORIGINAL" "$work/cp-original.txt" resume  original-java11-back

# Schema must not change: drop row-count comments, ignore sequence cursors.
normalize() { grep -v '^-- ' "$1" | sed -E 's/(START WITH|RESTART WITH) [0-9]+/\1 N/g'; }
normalize "$work/run/schema-original-java11.sql"       > "$work/schema-1.sql"
normalize "$work/run/schema-fork-java21.sql"           > "$work/schema-2.sql"
normalize "$work/run/schema-original-java11-back.sql"  > "$work/schema-3.sql"
diff -u "$work/schema-1.sql" "$work/schema-2.sql"
diff -u "$work/schema-1.sql" "$work/schema-3.sql"
echo "schema unchanged across the three steps ($(wc -l < "$work/schema-1.sql") lines)"
echo "ALL STEPS OK: $work"
