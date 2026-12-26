package io.proptastic;

import java.util.List;
import java.util.regex.Pattern;

/// The words of an answer the paper prints, read one after another.
final class EvalWords {
  private static final Pattern BRACKET = Pattern.compile("(?<bracket>[()])");
  private static final Pattern SPACES = Pattern.compile("[ ,]+");

  private final List<String> words;
  private int next;

  private EvalWords(List<String> words) {
    this.words = words;
  }

  /// `text`'s words, each bracket one of them.
  static EvalWords bracketed(String text) {
    var spaced = BRACKET.matcher(text).replaceAll(" ${bracket} ");
    return new EvalWords(SPACES.splitAsStream(spaced).filter(word -> !word.isEmpty()).toList());
  }

  /// `text`'s words without its brackets, which only group where each word takes a set number of
  /// parts.
  static EvalWords grouped(String text) {
    var brackets = List.of("(", ")");
    return new EvalWords(
        bracketed(text).words.stream().filter(word -> !brackets.contains(word)).toList());
  }

  String take() {
    return words.get(next++);
  }

  int number() {
    return Integer.parseInt(take());
  }

  /// The word `ahead` places after the next, still to be taken.
  String peek(int ahead) {
    return words.get(next + ahead);
  }

  /// Takes the next word, which must be `word`.
  void expect(String word) {
    var taken = take();
    if (!taken.equals(word)) {
      throw new IllegalArgumentException(taken + " where " + word + " belongs in " + words);
    }
  }

  /// Says every word has been read.
  void end() {
    if (next != words.size()) {
      throw new IllegalArgumentException("more than one answer in " + words);
    }
  }
}
