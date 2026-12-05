package io.proptastic.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.ServiceLoader;
import org.jspecify.annotations.Nullable;

/**
 * The agent, {@code -javaagent:proptastic-agent.jar=com/example/}: rewrites the named packages'
 * classes as they load, so {@code .threads(n)} switches threads inside them (decision 65). Nothing
 * in the JDK is changed: the code's own calls into it are what's rewritten. A class it can't
 * rewrite is left as it was, and said so on stderr.
 */
public final class Agent {
  private Agent() {}

  public static void premain(@Nullable String argument, Instrumentation instrumentation) {
    var scope = Scope.of(argument == null ? "" : argument);
    if (scope.packages().isEmpty()) {
      System.err.println(
          "proptastic agent: name the packages to rewrite, as"
              + " -javaagent:proptastic-agent.jar=com/example/; none are rewritten");
      return;
    }
    var jdk = Runtime.version();
    var rewriter =
        ServiceLoader.load(Rewriter.class, Agent.class.getClassLoader()).stream()
            .map(ServiceLoader.Provider::get)
            .filter(each -> each.runsOn(jdk))
            .findFirst();
    if (rewriter.isEmpty()) {
      System.err.println(
          "proptastic agent: no rewriter runs on JDK "
              + jdk.feature()
              + ", which needs 24 or later; none are rewritten");
      return;
    }
    instrumentation.addTransformer(new Transformer(rewriter.get(), scope));
  }

  /** Hands each class in scope to the rewriter. */
  private record Transformer(Rewriter rewriter, Scope scope) implements ClassFileTransformer {
    @Override
    public byte @Nullable [] transform(
        @Nullable ClassLoader loader,
        @Nullable String name,
        @Nullable Class<?> redefined,
        @Nullable ProtectionDomain domain,
        byte[] bytes) {
      if (name == null || !scope.holds(name)) {
        return null;
      }
      try {
        return rewriter.rewrite(bytes, scope, loader);
      } catch (RuntimeException | LinkageError broken) {
        System.err.println("proptastic agent: left " + name + " as it was: " + broken);
        return null;
      }
    }
  }
}
