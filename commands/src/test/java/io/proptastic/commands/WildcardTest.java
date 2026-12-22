package io.proptastic.commands;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** proptastic-rs's patterns: a {@code *} is any run of characters, and nothing else is special. */
class WildcardTest {
  @ParameterizedTest
  @CsvSource({
    "*,''",
    "*,a b",
    "a*,a",
    "*a,a",
    "a*c,ac",
    "a*c,abcbc",
    "*b*b*,abcb",
    "**,x",
    "*.Text$*(*),codec.Text$Inner#a(int)",
    "é*,é::à",
    "whole,whole"
  })
  void aStarIsAnyRunOfCharacters(String pattern, String name) {
    assertThat(new Wildcard(pattern).matches(name)).isTrue();
  }

  @ParameterizedTest
  @CsvSource({
    "a*,ba",
    "*a,ab",
    "ab*b,ab",
    "a*b*c,acb",
    "*b*b*,abc",
    "a.c*,abc",
    "a?*,ab",
    "[ab]*,a",
    "A*,ab"
  })
  void everyOtherCharacterIsItself(String pattern, String name) {
    assertThat(new Wildcard(pattern).matches(name)).isFalse();
  }
}
