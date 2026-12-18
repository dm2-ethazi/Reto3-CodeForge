#!/usr/bin/env sh
# Regenera la extensión que convierte `mvn jar:jar` en el ciclo `package`.
# Uso: herramientas/ciclo-jar/construir.sh <carpeta lib de Maven 3.9.x>
#   p. ej. ~/.m2/wrapper/dists/apache-maven-3.9.9/*/lib
# El JAR resultante se guarda en .mvn/repositorio, que el pom.xml usa como repositorio local.
set -eu
LIB="$1"
AQUI="$(cd "$(dirname "$0")" && pwd)"
REPO="$AQUI/../../.mvn/repositorio/com/codeforge/anuario-ciclo-jar/1.0.1"
CLASES="$(mktemp -d)"
SEP=":"
CP="$(ls "$LIB"/maven-core-*.jar "$LIB"/maven-model-3*.jar "$LIB"/javax.inject-*.jar "$LIB"/slf4j-api-*.jar | tr '\n' ':')"
# En Git Bash, javac es un programa de Windows: rutas y separador al estilo Windows.
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) SEP=";"; CP="$(cygpath -wp "$CP")"; CLASES="$(cygpath -w "$CLASES")";; esac

javac --release 17 -cp "$CP" -d "$CLASES" "$AQUI/src/com/codeforge/anuario/maven/CicloJar.java"
java -cp "$CP$SEP$CLASES" com.codeforge.anuario.maven.CicloJar
mkdir -p "$CLASES/META-INF/sisu" "$REPO"
echo "com.codeforge.anuario.maven.CicloJar" > "$CLASES/META-INF/sisu/javax.inject.Named"
jar --create --file "$REPO/anuario-ciclo-jar-1.0.1.jar" -C "$CLASES" .
cp "$AQUI/pom.xml" "$REPO/anuario-ciclo-jar-1.0.1.pom"
for f in "$REPO"/*.jar "$REPO"/*.pom; do sha1sum "$f" | cut -c1-40 > "$f.sha1"; done
rm -rf "$CLASES"
echo "Extensión regenerada en $REPO"
