package io.proptastic.commands;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A setting asked for that the property ran without: the build's own setting beat it, or the
 * chain's {@code .seed(…)} did (decision 49). Said as a note under the summary, and in {@code
 * run-finished}'s {@code overridden}.
 *
 * @param setting {@code seed}, {@code profile} or {@code tries}
 * @param option the option as given: {@code --seed=0x1}, {@code --replay}
 * @param asked the value asked for
 * @param ran the value it ran with
 * @param chain whether the chain's {@code .seed(…)} beat it, else the build's setting
 * @param properties the properties it ran so, by id
 * @param all whether every property that ran did
 */
public record Overridden(
    String setting,
    String option,
    String asked,
    String ran,
    boolean chain,
    List<String> properties,
    boolean all) {

  /** A property that ran, as the manifest has it after the run, and whether it replayed. */
  public record Ran(Manifest.Property property, boolean replayed) {}

  private record Difference(
      String setting, String option, String asked, String ran, boolean chain) {}

  /** The settings {@code options} asked for that the properties {@code ran} ran without. */
  public static List<Overridden> of(Options options, List<Ran> ran) {
    var found = new ArrayList<Overridden>();
    for (var each : ran) {
      for (var difference : differences(options, each.property())) {
        if (each.replayed() && difference.setting().equals("seed")) {
          // a saved counterexample failing again ran from its own seed
          continue;
        }
        add(found, difference, each.property().id());
      }
    }
    return found.stream()
        .map(
            overridden ->
                new Overridden(
                    overridden.setting,
                    overridden.option,
                    overridden.asked,
                    overridden.ran,
                    overridden.chain,
                    List.copyOf(overridden.properties),
                    overridden.properties.size() == ran.size()))
        .toList();
  }

  private static void add(List<Overridden> found, Difference difference, String id) {
    for (var had : found) {
      if (had.setting.equals(difference.setting())
          && had.ran.equals(difference.ran())
          && had.chain == difference.chain()) {
        had.properties.add(id);
        return;
      }
    }
    var properties = new ArrayList<String>();
    properties.add(id);
    found.add(
        new Overridden(
            difference.setting(),
            difference.option(),
            difference.asked(),
            difference.ran(),
            difference.chain(),
            properties,
            false));
  }

  private static List<Difference> differences(Options options, Manifest.Property property) {
    var differ = new ArrayList<Difference>();
    options
        .value("seed")
        .filter(asked -> !hex(asked).equals(hex(property.seed())))
        .ifPresent(
            asked ->
                differ.add(
                    new Difference(
                        "seed",
                        "--seed=" + asked,
                        asked,
                        property.seed(),
                        property.seeded().equals("chain"))));
    options
        .value("profile")
        .filter(asked -> !asked.equals(property.profile()))
        .ifPresent(
            asked ->
                differ.add(
                    new Difference(
                        "profile", "--profile=" + asked, asked, property.profile(), false)));
    tries(options, property).ifPresent(differ::add);
    return differ;
  }

  /**
   * The tries asked for, {@code --replay}'s none or {@code --tries}, when the property's differ.
   */
  private static Optional<Difference> tries(Options options, Manifest.Property property) {
    var tries =
        options.flag("replay")
            ? Optional.of(Map.entry("--replay", "0"))
            : options.value("tries").map(asked -> Map.entry("--tries=" + asked, asked));
    var ran = Long.toUnsignedString(property.tries());
    return tries
        .filter(asked -> !unsigned(asked.getValue()).equals(Optional.of(property.tries())))
        .map(asked -> new Difference("tries", asked.getKey(), asked.getValue(), ran, false));
  }

  /** A seed's value, {@code 0x} or {@code 0X} and hex digits, or hex digits alone. */
  private static Optional<Long> hex(String seed) {
    var digits = seed.startsWith("0x") || seed.startsWith("0X") ? seed.substring(2) : seed;
    try {
      return Optional.of(Long.parseUnsignedLong(digits, 16));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  private static Optional<Long> unsigned(String number) {
    try {
      return Optional.of(Long.parseUnsignedLong(number));
    } catch (NumberFormatException e) {
      return Optional.empty();
    }
  }

  /** What a person reads of it. */
  public String said() {
    if (chain) {
      boolean one = properties.size() == 1;
      return Text.listed(properties)
          + (one ? " fixes its" : " fix their")
          + " seed in the chain, .seed("
          + ran
          + "), which wins over "
          + option;
    }
    var whose = all ? "" : " for " + Text.listed(properties);
    return "the build sets proptastic."
        + setting
        + "="
        + ran
        + whose
        + ", which wins over "
        + option;
  }

  /** As {@code run-finished}'s {@code overridden} has it. */
  public Map<String, Object> event() {
    var event = new LinkedHashMap<String, Object>();
    event.put("setting", setting);
    event.put("option", option);
    event.put("asked", asked);
    event.put("ran", ran);
    event.put("by", chain ? "chain" : "build");
    event.put("properties", properties);
    return event;
  }
}
