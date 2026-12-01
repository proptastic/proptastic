package io.proptastic;

/**
 * The model client exactly as proptastic ships it ({@code Model.Running.ask}, JSON lines through a
 * {@code BufferedReader}), opened up for the spike's bench, which lives outside the package.
 */
public final class ShippedModel implements AutoCloseable {
  private final Model.Running running;

  private ShippedModel(Model.Running running) {
    this.running = running;
  }

  public static ShippedModel start(String... command) {
    return new ShippedModel(Model.command(command).start());
  }

  /** The model's outcome and answer for one try's values. */
  public Object[] ask(Object[] values) {
    var answer = running.ask(values);
    return new Object[] {answer.outcome(), answer.value()};
  }

  @Override
  public void close() {
    running.close();
  }
}
