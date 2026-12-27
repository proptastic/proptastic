package drawing;

import static drawing.EveryStateTest.Light.AMBER;
import static drawing.EveryStateTest.Light.GREEN;
import static drawing.EveryStateTest.Light.RED;
import static io.proptastic.Proptastic.forAll;
import static io.proptastic.Proptastic.steps;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Every state: a stateful test of a small model visits each state once in place of random runs. */
class EveryStateTest {
  // snippet: every-state-crossing
  enum Light {
    RED,
    GREEN,
    AMBER
  }

  /** Two lights at a crossing, each stepping red, green, amber. */
  static class Crossing {
    Light north = RED;
    Light east = RED;

    void north() {
      north = next(north, east);
    }

    void east() {
      east = next(east, north);
    }

    /** What `light` steps to: green has to wait for the other's red. */
    Light next(Light light, Light other) {
      return switch (light) {
        case RED -> other == RED ? GREEN : RED;
        case GREEN -> AMBER;
        case AMBER -> RED;
      };
    }

    boolean oneIsRed() {
      return north == RED || east == RED;
    }
  }

  // end snippet

  /** One that goes green as soon as the other isn't. */
  static final class HastyCrossing extends Crossing {
    @Override
    Light next(Light light, Light other) {
      return light == RED && other != GREEN ? GREEN : super.next(light, other);
    }
  }

  // snippet: every-state-passes
  @Test
  void oneLightIsAlwaysRed() {
    forAll(
            steps(Crossing::new)
                .step("north", Crossing::north)
                .step("east", Crossing::east)
                .invariant("one light is red", Crossing::oneIsRed))
        .inEveryState(crossing -> List.of(crossing.north, crossing.east))
        .check();
  }

  // end snippet

  @Tag("failing")
  // snippet: every-state-hasty
  @Test
  void oneHastyLightIsAlwaysRed() {
    forAll(
            steps(HastyCrossing::new)
                .step("north", Crossing::north)
                .step("east", Crossing::east)
                .invariant("one light is red", Crossing::oneIsRed))
        .inEveryState(crossing -> List.of(crossing.north, crossing.east))
        .check();
  }

  // end snippet

  @Tag("failing")
  // snippet: every-state-left-out
  @Test
  void oneLightIsAlwaysRedByTheNorthAlone() {
    forAll(
            steps(Crossing::new)
                .step("north", Crossing::north)
                .step("east", Crossing::east)
                .invariant("one light is red", Crossing::oneIsRed))
        .inEveryState(crossing -> crossing.north)
        .check();
  }
  // end snippet
}
