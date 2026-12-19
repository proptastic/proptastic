package io.proptastic;

/// Identifiers with a check (decision 98): a body drawn by construction, then its check, so every
/// value passes; `.mistyped()` changes one character so the check catches it, for a validator's
/// other side. A counterexample shrinks toward the body of zeros, or the first letters, and the
/// first country.
public final class IdentifierDomain extends Domain<String> {
  private final Identifier identifier;
  private final boolean mistyped;

  IdentifierDomain(Identifier identifier, boolean mistyped) {
    this.identifier = identifier;
    this.mistyped = mistyped;
  }

  /// Each identifier with one character typed wrong, a digit for another digit or a letter for
  /// another letter, which its check catches: what a validator must refuse.
  ///
  /// ```java
  /// forAll(isbns().mistyped()).check(isbn -> {
  ///   int sum = 0;
  ///   for (int at = 0; at < isbn.length(); at++) {
  ///     sum += (isbn.charAt(at) - '0') * (at % 2 == 0 ? 1 : 3);
  ///   }
  ///   assertNotEquals(0, sum % 10);
  /// });
  /// ```
  public Domain<String> mistyped() {
    return new IdentifierDomain(identifier, true);
  }

  @Override
  String shape() {
    return identifier.word() + (mistyped ? ".mistyped" : "");
  }

  @Override
  String drawFrom(Source source) {
    var valid = identifier.withCheck(identifier.body(source));
    if (!mistyped) {
      return valid;
    }
    var at = (int) source.choice(valid.length() - 1L);
    var alphabet = identifier.alphabetAt(valid, at);
    int from = alphabet.indexOf(valid.charAt(at));
    var step = 1 + (int) source.choice(alphabet.length() - 2L);
    // each other character in turn from the one drawn, until the check catches it, as one always
    // does for a digit and nearly always for a letter
    for (int tried = 0; tried < alphabet.length() - 1; tried++) {
      int other = (from + step + tried) % alphabet.length();
      if (other == from) {
        continue;
      }
      var typed = valid.substring(0, at) + alphabet.charAt(other) + valid.substring(at + 1);
      if (!identifier.valid(typed)) {
        return typed;
      }
    }
    throw new Source.Rejected(
        ".mistyped()", "no change at one place in " + valid + " that its check catches");
  }
}
