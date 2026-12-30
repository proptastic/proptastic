package io.proptastic.gradle;

import java.util.LinkedHashMap;
import java.util.Map;
import org.gradle.api.provider.Property;

/**
 * {@code proptastic { }}: an entry for each of the library's settings, named in camel case without
 * {@code PROPTASTIC_}, {@code corpusRecord} for {@code PROPTASTIC_CORPUS_RECORD}, each set as its
 * variable on every test task. {@code -Pproptastic.<name>} beats it.
 */
public abstract class ProptasticExtension {
  /** {@code PROPTASTIC_SEED}. */
  public abstract Property<String> getSeed();

  /** {@code PROPTASTIC_TRIES}. */
  public abstract Property<String> getTries();

  /** {@code PROPTASTIC_SHRINK}. */
  public abstract Property<String> getShrink();

  /** {@code PROPTASTIC_REDRAWS}. */
  public abstract Property<String> getRedraws();

  /** {@code PROPTASTIC_PROFILE}. */
  public abstract Property<String> getProfile();

  /** {@code PROPTASTIC_BUDGET}. */
  public abstract Property<String> getBudget();

  /** {@code PROPTASTIC_CERTAINTY}. */
  public abstract Property<String> getCertainty();

  /** {@code PROPTASTIC_INCOMPLETE}. */
  public abstract Property<String> getIncomplete();

  /** {@code PROPTASTIC_REPLAY}. */
  public abstract Property<String> getReplay();

  /** {@code PROPTASTIC_DIR}. */
  public abstract Property<String> getDir();

  /** {@code PROPTASTIC_CORPUS}. */
  public abstract Property<String> getCorpus();

  /** {@code PROPTASTIC_CORPUS_RECORD}. */
  public abstract Property<String> getCorpusRecord();

  /** {@code PROPTASTIC_CORPUS_REKEY}. */
  public abstract Property<String> getCorpusRekey();

  /** {@code PROPTASTIC_FUZZ_KEEP}. */
  public abstract Property<String> getFuzzKeep();

  /** {@code PROPTASTIC_MODELS}. */
  public abstract Property<String> getModels();

  /** {@code PROPTASTIC_TLC}. */
  public abstract Property<String> getTlc();

  /** {@code PROPTASTIC_MODEL_UNAVAILABLE_SKIP}. */
  public abstract Property<String> getModelUnavailableSkip();

  /** {@code PROPTASTIC_STATISTICS}. */
  public abstract Property<String> getStatistics();

  /** {@code PROPTASTIC_TOKENS}. */
  public abstract Property<String> getTokens();

  /** {@code PROPTASTIC_COLOR}. */
  public abstract Property<String> getColor();

  /** {@code PROPTASTIC_NUMBERS}. */
  public abstract Property<String> getNumbers();

  /** {@code PROPTASTIC_EXPLAIN}. */
  public abstract Property<String> getExplain();

  /** {@code PROPTASTIC_AGENT}. */
  public abstract Property<String> getAgent();

  /** {@code PROPTASTIC_COMMANDS}. */
  public abstract Property<String> getCommands();

  /** {@code PROPTASTIC_EVENTS}. */
  public abstract Property<String> getEvents();

  /** {@code PROPTASTIC_LOG}. */
  public abstract Property<String> getLog();

  /** {@code PROPTASTIC_MUTANT}. */
  public abstract Property<String> getMutant();

  /** {@code PROPTASTIC_CORPUS_MATRIX}. */
  public abstract Property<String> getCorpusMatrix();

  /** Each entry by its name. */
  Map<String, Property<String>> entries() {
    var entries = new LinkedHashMap<String, Property<String>>(running());
    entries.putAll(kept());
    return entries;
  }

  /** The entries for how a property runs and searches. */
  private Map<String, Property<String>> running() {
    return Map.ofEntries(
        Map.entry("seed", getSeed()),
        Map.entry("tries", getTries()),
        Map.entry("shrink", getShrink()),
        Map.entry("redraws", getRedraws()),
        Map.entry("profile", getProfile()),
        Map.entry("budget", getBudget()),
        Map.entry("certainty", getCertainty()),
        Map.entry("incomplete", getIncomplete()),
        Map.entry("replay", getReplay()),
        Map.entry("dir", getDir()),
        Map.entry("corpus", getCorpus()),
        Map.entry("corpusRecord", getCorpusRecord()),
        Map.entry("corpusRekey", getCorpusRekey()));
  }

  /** The entries for what's kept and said. */
  private Map<String, Property<String>> kept() {
    return Map.ofEntries(
        Map.entry("fuzzKeep", getFuzzKeep()),
        Map.entry("models", getModels()),
        Map.entry("tlc", getTlc()),
        Map.entry("modelUnavailableSkip", getModelUnavailableSkip()),
        Map.entry("statistics", getStatistics()),
        Map.entry("tokens", getTokens()),
        Map.entry("color", getColor()),
        Map.entry("numbers", getNumbers()),
        Map.entry("explain", getExplain()),
        Map.entry("agent", getAgent()),
        Map.entry("commands", getCommands()),
        Map.entry("events", getEvents()),
        Map.entry("log", getLog()),
        Map.entry("mutant", getMutant()),
        Map.entry("corpusMatrix", getCorpusMatrix()));
  }
}
