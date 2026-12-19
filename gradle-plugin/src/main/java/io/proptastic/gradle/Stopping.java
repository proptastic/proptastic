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
 * answer (decision 102): what the CLI prints for its exit 130, from whatever events were written.
 * And what it undoes, and says, when the build fails before it could answer, as {@code example}
 * takes out a pin whose line didn't compile. A task sets them as it's set up, and clears them once
 * it answers itself; a flow action says them after the build.
 */
public final class Stopping {
  private static final String KEY = "proptastic.stopping";

  private final AtomicReference<Supplier<String>> said = new AtomicReference<>(() -> "");
  private final AtomicReference<Supplier<String>> failed = new AtomicReference<>(() -> "");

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
          spec.getParameters()
              .getFailed()
              .set(
                  providers
                      .getBuildWorkResult()
                      .map(result ->
                          result.getFailure().isPresent() ? stopping.failed.get().get() : ""));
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

  /** What to undo, and say, if the build fails from now on, cancelled or not. */
  void onFailure(Supplier<String> undone) {
    this.failed.set(undone);
  }

  /** Nothing to say: the command answered itself. */
  void clear() {
    said.set(() -> "");
    failed.set(() -> "");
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
    /**
     * Whether the build was cancelled, and what to say if it was; what a failed build undid, and
     * says.
     */
    public interface Parameters extends FlowParameters {
      /** Whether the build was cancelled. */
      @Input
      Property<Boolean> getCancelled();

      /** What to say if it was. */
      @Input
      Property<String> getSaid();

      /** What a failed build undid, to say if it failed. */
      @Input
      Property<String> getFailed();
    }

    @Override
    public void execute(Parameters parameters) {
      var said = parameters.getSaid().getOrElse("");
      if (parameters.getCancelled().getOrElse(false) && !said.isEmpty()) {
        Logging.getLogger(Stopping.class).quiet(said.stripTrailing());
      }
      var failed = parameters.getFailed().getOrElse("");
      if (!failed.isEmpty()) {
        Logging.getLogger(Stopping.class).quiet(failed.stripTrailing());
      }
    }
  }
}
