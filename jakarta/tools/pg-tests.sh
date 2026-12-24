#!/usr/bin/env bash
# Runs the persistence suites on a throwaway PostgreSQL, three modules at a time.
# Usage: pg-tests.sh DIR [module]...   Needs initdb, pg_ctl and createdb in PATH.
# Environment: JAVA_HOME (JDK 21), MVN, SETTINGS and REPO as in jakarta/README.md.
#   JVM  java executable for the tests ($JAVA_HOME/bin/java)
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
dir="$(realpath -m "${1:?usage: pg-tests.sh DIR [module]...}")"; shift
MVN="${MVN:-mvn}"; SETTINGS="${SETTINGS:-$root/docs/java21/maven-settings.xml}"
REPO="${REPO:?set REPO to the Maven repository holding the fork}"
JVM="${JVM:-${JAVA_HOME:?set JAVA_HOME to a JDK 21}/bin/java}"
(( $# )) || set -- jbpm-kie-services jbpm-runtime-manager jbpm-case-mgmt-impl \
  jbpm-human-task-core jbpm-executor jbpm-human-task-audit jbpm-persistence-jpa jbpm-audit
[[ -e "$dir" ]] && { echo "$dir already exists"; exit 1; }
mkdir -p "$dir"; : > "$dir/status"
export PGPASSWORD=sasa
port="$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1])')"
initdb -D "$dir/data" -U sa -A scram-sha-256 --pwfile=<(echo sasa) > "$dir/initdb.log"
trap 'pg_ctl -D "$dir/data" -m fast stop > /dev/null' EXIT
pg_ctl -w -D "$dir/data" -l "$dir/server.log" start > /dev/null \
  -o "-c listen_addresses=127.0.0.1 -p $port -k /tmp -c fsync=off -c max_connections=400 -c max_prepared_transactions=100"
"$MVN" -q -B -ntp -s "$SETTINGS" "-Dmaven.repo.local=$REPO" \
  org.apache.maven.plugins:maven-dependency-plugin:3.1.1:get -Dartifact=org.postgresql:postgresql:42.7.7 -f "$root/jakarta/pom.xml"
driver="$REPO/org/postgresql/postgresql/42.7.7/postgresql-42.7.7.jar"
# Each JVM needs its own Narayana node; the recovery port is shared otherwise.
export JAVA_TOOL_OPTIONS="-DCoreEnvironmentBean.processImplementationClassName=com.arjuna.ats.internal.arjuna.utils.UuidProcessId -DCoordinatorEnvironmentBean.transactionStatusManagerEnable=false"

run() {
  local module="$1" db="${1//-/_}" rc=0
  createdb -h 127.0.0.1 -p "$port" -U sa "$db"
  "$MVN" -o -B -ntp -s "$SETTINGS" "-Dmaven.repo.local=$REPO" "-Djvm=$JVM" -f "$root/pom.xml" -pl ":$module" \
    -Dmaven.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect \
    -Dmaven.datasource.classname=org.postgresql.xa.PGXADataSource \
    -Dmaven.jdbc.driver.class=org.postgresql.Driver "-Dmaven.jdbc.driver.jar=$driver" \
    -Dmaven.jdbc.username=sa -Dmaven.jdbc.password=sasa -Dmaven.jdbc.schema=public \
    -Dmaven.jdbc.db.server=localhost "-Dmaven.jdbc.db.port=$port" "-Dmaven.jdbc.db.name=$db" \
    "-Dmaven.jdbc.url=jdbc:postgresql://localhost:$port/$db" test > "$dir/$module.log" 2>&1 || rc=$?
  echo "$module rc=$rc $(grep -aE '^\[[A-Z]+\] Tests run: [0-9]+, F[^-]*$' "$dir/$module.log" | tail -1)" >> "$dir/status"
}
for module in "$@"; do
  while (( $(jobs -rp | wc -l) >= 3 )); do wait -n || true; done
  run "$module" &
done
wait
cat "$dir/status"
! grep -qv 'rc=0' "$dir/status"
