#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p target
maven=("${MVN_BIN:-mvn}" -B -ntp "$@")
"${maven[@]}" org.apache.maven.plugins:maven-dependency-plugin:3.1.1:build-classpath -Dmdep.outputFile=target/tools.cp
cp=$(cat target/tools.cp)
inputs=()
poms=()
IFS=: read -ra jars <<< "$cp"
for jar in "${jars[@]}"; do
    case "$jar" in
        *-7.74.1.Final.jar) version=7.74.1.Final ;;
        */hornetq-jms-*-2.4.7.Final.jar) version=2.4.7.Final ;;
        */subethasmtp-3.1.6.jar) version=3.1.6 ;;
        */antlr4-runtime-4.9.2.jar) version=4.9.2 ;;
        *) continue ;;
    esac
    name=$(basename "$jar" .jar)
    sed -e '0,/<version>3.1.6<\/version>/s|<version>3.1.6</version>|<version>3.1.6-java21-jakarta</version>|' \
        -e '0,/<\/parent>/s|</parent>|</parent>\n  <version>'"${version}"'-java21-jakarta</version>|' \
        -e 's/\${project.version}/'"$version"'/g' \
        -e 's/jboss-transaction-spi-jakarta/jboss-transaction-spi/g' \
        -e 's@<artifactId>jboss-transaction-spi</artifactId>@&<version>8.0.0.Final</version>@' \
        "${jar%.jar}.pom" > "target/$name.pom"
    # The FEEL grammar needs ANTLR 4.9.2. Hibernate requires a different serialization format.
    if [[ $name == antlr4-runtime-* || $name == kie-dmn-feel-* ]]; then
        sed -i 's|<artifactId>antlr4-runtime</artifactId>|<artifactId>antlr4-runtime-feel</artifactId>|' "target/$name.pom"
        if [[ $name == kie-dmn-feel-* ]]; then
            sed -i 's|<artifactId>antlr4-runtime-feel</artifactId>|&<version>4.9.2-java21-jakarta</version>|' "target/$name.pom"
        fi
    fi
    inputs+=("$jar" "target/$name.jar")
    poms+=("$name")
done
[[ ${#poms[@]} == 13 ]]
"$JAVA_HOME/bin/java" -cp "$cp" Port.java "${inputs[@]}"
for name in "${poms[@]}"; do
    "${maven[@]}" org.apache.maven.plugins:maven-install-plugin:2.5.2:install-file \
        -Dfile="target/$name.jar" -DpomFile="target/$name.pom" -Dpackaging=jar
done
