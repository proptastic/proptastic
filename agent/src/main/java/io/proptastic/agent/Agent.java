package io.proptastic.agent;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;
import java.util.Optional;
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

  /**
   * The JVM's entry point for {@code -javaagent}: {@code argument} is what follows the jar's {@code
   * =}, read as a {@link Scope}.
   */
  public static void premain(@Nullable String argument, Instrumentation instrumentation) {
    var scope = Scope.of(argument == null ? "" : argument);
    if (scope.names().isEmpty()) {
      System.err.println(
          "proptastic agent: name the packages to rewrite, as"
              + " -javaagent:proptastic-agent.jar=com/example/; none are rewritten");
      return;
    }
    var jdk = Runtime.version();
    var rewriter = rewriterFor(jdk);
    if (rewriter.isEmpty()) {
      System.err.println(
          "proptastic agent: no rewriter runs on JDK "
              + jdk.feature()
              + ", which needs 24 or later; none are rewritten");
      return;
    }
    var seen = new Seen(scope);
    instrumentation.addTransformer(new Transformer(rewriter.get(), scope, seen));
    Runtime.getRuntime().addShutdownHook(new Thread(() -> sayUnmatched(seen), "proptastic-agent"));
  }

  /**
   * The first rewriter that runs on {@code jdk}. One built for a later JDK can't load on this one,
   * as the JDK 24 rewriter can't on 17, so it's passed over rather than ending the JVM.
   */
  private static Optional<Rewriter> rewriterFor(Runtime.Version jdk) {
    var rewriters = ServiceLoader.load(Rewriter.class, Agent.class.getClassLoader()).iterator();
    while (true) {
      try {
        if (!rewriters.hasNext()) {
          return Optional.empty();
        }
        var rewriter = rewriters.next();
        if (rewriter.runsOn(jdk)) {
          return Optional.of(rewriter);
        }
      } catch (UnsupportedClassVersionError builtForLater) {
        // the next one, if any
      }
    }
  }

  /** Says each name no class that loaded matched, once, as the JVM ends. */
  private static void sayUnmatched(Seen seen) {
    seen.unmatched().forEach(name -> System.err.println(Seen.said(name)));
  }

  /** Hands each class in scope to the rewriter, noting which names it matched. */
  private record Transformer(Rewriter rewriter, Scope scope, Seen seen)
      implements ClassFileTransformer {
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
      seen.loaded(name);
      try {
        return rewriter.rewrite(bytes, scope, loader);
      } catch (RuntimeException | LinkageError broken) {
        System.err.println("proptastic agent: left " + name + " as it was: " + broken);
        return null;
      }
    }
  }
}
