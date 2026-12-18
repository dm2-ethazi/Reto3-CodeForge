package com.codeforge.anuario.maven;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.execution.MavenSession;
import org.slf4j.LoggerFactory;

/**
 * Hace que {@code mvn jar:jar} empaquete aunque no exista {@code target/}.
 *
 * <p>Invocado suelto, el goal {@code jar:jar} no compila: solo mete en el JAR
 * lo que ya haya en {@code target/classes}, así que sobre un árbol limpio deja
 * un JAR vacío. Esta extensión cambia ese goal por la fase {@code package}
 * (compila, prueba, {@code jar:jar} y Shade), que produce el JAR ejecutable con
 * todas las dependencias. Si la orden ya incluye una fase que empaqueta, solo se
 * quita {@code jar:jar} para que no sustituya el JAR completo por uno sin
 * dependencias.</p>
 *
 * <p>Reconoce también la forma larga del goal
 * ({@code org.apache.maven.plugins:maven-jar-plugin[:versión]:jar}), que es la
 * que lanzan IntelliJ y NetBeans desde su panel de Maven.</p>
 */
@Named("anuario-ciclo-jar")
@Singleton
public class CicloJar extends AbstractMavenLifecycleParticipant {

    private static final List<String> FASES_QUE_EMPAQUETAN =
            List.of("package", "pre-integration-test", "integration-test",
                    "post-integration-test", "verify", "install", "deploy");

    /** {@code jar:jar} en forma corta o larga, con o sin grupo y versión. */
    private static final Pattern GOAL_JAR =
            Pattern.compile("(org\\.apache\\.maven\\.plugins:)?(jar|maven-jar-plugin)(:[^:]+)?:jar");

    @Override
    public void afterProjectsRead(MavenSession sesion) {
        List<String> metas = reescribir(sesion.getRequest().getGoals());
        if (metas != null) {
            LoggerFactory.getLogger(CicloJar.class).info(
                    "jar:jar suelto no compila (dejaria un JAR vacio): se ejecuta {}", metas);
            sesion.getRequest().setGoals(metas);
        }
    }

    /**
     * Calcula los goals que deben ejecutarse.
     *
     * @param originales goals de la línea de órdenes
     * @return goals nuevos, o {@code null} si no hay {@code jar:jar} que cambiar
     */
    static List<String> reescribir(List<String> originales) {
        List<String> metas = new ArrayList<>(originales);
        if (!metas.removeIf(meta -> GOAL_JAR.matcher(meta).matches())) {
            return null;
        }
        if (metas.stream().noneMatch(FASES_QUE_EMPAQUETAN::contains)) {
            metas.add("package");
        }
        return metas;
    }

    /** Autocomprobación: {@code java CicloJar.java} con la API de Maven en el classpath. */
    public static void main(String[] args) {
        comprobar(List.of("jar:jar"), List.of("package"));
        comprobar(List.of("clean", "jar:jar"), List.of("clean", "package"));
        comprobar(List.of("install", "jar:jar"), List.of("install"));
        comprobar(List.of("clean", "package"), null);
        comprobar(List.of("clean", "org.apache.maven.plugins:maven-jar-plugin:jar"),
                List.of("clean", "package"));
        comprobar(List.of("org.apache.maven.plugins:maven-jar-plugin:3.4.1:jar"), List.of("package"));
        comprobar(List.of("maven-jar-plugin:jar"), List.of("package"));
        comprobar(List.of("jar:test-jar"), null);
        System.out.println("CicloJar: comprobaciones correctas");
    }

    private static void comprobar(List<String> entrada, List<String> esperado) {
        List<String> real = reescribir(entrada);
        if (esperado == null ? real != null : !esperado.equals(real)) {
            throw new AssertionError(entrada + " -> " + real + ", se esperaba " + esperado);
        }
    }
}
