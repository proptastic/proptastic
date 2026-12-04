package io.proptastic.gradle;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.gradle.api.BuildCancelledException;
import org.gradle.api.Project;
import org.gradle.api.flow.FlowAction;
import org.gradle.api.flow.FlowParameters;
import org.gradle.api.flow.FlowProviders;
import org.gradle.api.flow.FlowScope;
import org.gradle.api.logging.Logging;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;

/**
 * What a command says when the build is cancelled, Ctrl-C or the daemon cancelled, before it could
 * answer (decision 102): what the CLI prints for its exit 130, from whatever events were written. A
 * task sets it as it's set up, and clears it once it answers itself; a flow action says it after a
 * cancelled build.
 */
public final class Stopping {
  private static final String KEY = "proptastic.stopping";

  private final AtomicReference<Supplier<String>> said = new AtomicReference<>(() -> "");

  private Stopping() {}

  /** The project's, made once, with the flow action that says it after a cancelled build. */
  static Stopping of(Project project, FlowScope flows, FlowProviders providers) {
    var extra = project.getExtensions().getExtraProperties();
    var stopping = new Stopping();
    extra.set(KEY, stopping);
    var cancelled =
        providers.getBuildWorkResult().map(result -> result.getFailure().map(Stopping::cancelled));
    flows.always(
        Said.class,
        spec -> {
          spec.getParameters().getCancelled().set(cancelled.map(failure -> failure.orElse(false)));
          spec.getParameters().getSaid().set(project.provider(() -> stopping.said.get().get()));
        });
    return stopping;
  }

  /** The project's. */
  static Stopping of(Project project) {
    return (Stopping) Objects.requireNonNull(project.getExtensions().getExtraProperties().get(KEY));
  }

  /** What to say if the build is cancelled from now on. */
  void set(Supplier<String> said) {
    this.said.set(said);
  }

  /** Nothing to say: the command answered itself. */
  void clear() {
    said.set(() -> "");
  }

  /** Whether {@code failure}, or what caused it, is the build being cancelled. */
  static boolean cancelled(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof BuildCancelledException) {
        return true;
      }
    }
    return false;
  }

  /** Says what the command left to say, once the build has been cancelled. */
  public abstract static class Said implements FlowAction<Said.Parameters> {
    /** Whether the build was cancelled, and what to say if it was. */
    public interface Parameters extends FlowParameters {
      @Input
      Property<Boolean> getCancelled();

      @Input
      Property<String> getSaid();
    }

    @Override
    public void execute(Parameters parameters) {
      var said = parameters.getSaid().getOrElse("");
      if (parameters.getCancelled().getOrElse(false) && !said.isEmpty()) {
        Logging.getLogger(Stopping.class).quiet(said.stripTrailing());
      }
    }
  }
}
