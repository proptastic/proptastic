package io.proptastic.spike.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.List;

/**
 * SPIKE (option C): a pure-Java agent, {@code -javaagent:agent.jar=com/example/}, that gives
 * proptastic switch points in the named packages' own classes. Nothing in the JDK is changed: the
 * code's own calls into it are what's instrumented.
 */
public final class Agent {
  private Agent() {}

  public static void premain(String arguments, Instrumentation instrumentation) {
    var packages = List.of(arguments == null ? "" : arguments).stream()
        .flatMap(list -> List.of(list.split(",")).stream())
        .filter(prefix -> !prefix.isBlank())
        .toList();
    instrumentation.addTransformer(
        new ClassFileTransformer() {
          @Override
          public byte[] transform(
              ClassLoader loader,
              String name,
              Class<?> redefined,
              ProtectionDomain domain,
              byte[] bytes) {
            if (name == null || packages.stream().noneMatch(name::startsWith)) {
              return null;
            }
            try {
              return Instrumenter.instrument(bytes, packages);
            } catch (RuntimeException | Error broken) {
              System.err.println("proptastic agent: left " + name + " as it was: " + broken);
              return null;
            }
          }
        });
  }
}
