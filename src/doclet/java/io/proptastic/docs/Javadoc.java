package io.proptastic.docs;

import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A doc comment as the Markdown the docs' API reference renders. A Markdown comment ({@code ///})
 * is that already, but for a link with words of its own, {@code [words][Domain#map]}, which reads
 * as the words then the reference, as a javadoc link with words does. A javadoc comment's {@code
 * {@code x}} reads as code, {@code {@link Domain#map}} as a reference {@link ApiModel} makes a
 * link, paragraphs, lists and {@code <pre>} blocks as Markdown's own, and the HTML entities a
 * comment escapes with read.
 */
final class Javadoc {
  private Javadoc() {}

  /**
   * {@code {@link Type#member(Args) label}}, {@code {@linkplain …}}: its target, then its words.
   */
  private static final Pattern LINK =
      Pattern.compile("\\{@link(?:plain)?\\s+(?<target>[^\\s}]+)(?:\\s+(?<label>[^}]*))?}");

  /**
   * {@code [its words][Type#member(Args)]}, a Markdown comment's link with words of its own: its
   * words, then its target.
   */
  private static final Pattern LABELLED =
      Pattern.compile("(?<!\\\\)\\[(?<label>[^\\]\\[]+)\\]\\[(?<target>[^\\]\\[\\s]+)\\]");

  /** {@code {@value #MOST}}: the constant it names. */
  private static final Pattern VALUE = Pattern.compile("\\{@value\\s+#?(?<constant>[^\\s}]+)\\s*}");

  /** {@code <pre>{@code …}</pre>} or {@code <pre>…</pre>}: a block of code. */
  private static final Pattern PRE =
      Pattern.compile("<pre>(?:\\{@code)?\\n?(?<code>.*?)\\n?\\s*(?:})?</pre>", Pattern.DOTALL);

  static String asMarkdown(String comment) {
    var text = PRE.matcher(comment).replaceAll(Javadoc::fenced);
    text = code(text);
    text = LINK.matcher(text).replaceAll(Javadoc::reference);
    text = LABELLED.matcher(text).replaceAll(Javadoc::reference);
    // A Markdown reference escapes an array's brackets, [#edges(Object\[\])], which the page reads
    text = text.replace("\\[\\]", "[]");
    text = VALUE.matcher(text).replaceAll(found -> "`" + found.group("constant") + "`");
    text = text.replaceAll("\\{@literal +([^}]*)}", "$1").replace("{@inheritDoc}", "");
    text = text.replaceAll("(?m)^\\s*<p>\\s*", "\n").replace("<p>", "\n\n");
    text = text.replaceAll("</?ul>", "").replaceAll("(?m)^\\s*<li>\\s*", "- ");
    text = text.replace("</li>", "");
    text = text.replaceAll("</?em>", "*").replaceAll("</?(?:b|strong)>", "**");
    return text.replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#64;", "@")
        .replace("&amp;", "&");
  }

  /** A {@code <pre>} block as a fenced one, its lines as written. */
  private static String fenced(MatchResult pre) {
    return Matcher.quoteReplacement("\n```java\n" + pre.group("code").stripIndent() + "\n```\n");
  }

  /** {@code [Type#member(Args)]}, with the link's own words before it, if it has any. */
  private static String reference(MatchResult link) {
    var target = link.group("target").replaceAll("\\(.*", "");
    var label = link.group("label");
    var reference = "[" + target + "]";
    return Matcher.quoteReplacement(
        label == null || label.isBlank() ? reference : label + " " + reference);
  }

  /**
   * Each {@code {@code …}} as Markdown code: its braces balanced, as a {@code {@code}} may hold a
   * lambda's, and in double backticks when it holds a backtick.
   */
  private static String code(String text) {
    var out = new StringBuilder();
    int at = 0;
    while (true) {
      int start = text.indexOf("{@code", at);
      if (start < 0) {
        return out.append(text, at, text.length()).toString();
      }
      out.append(text, at, start);
      int depth = 1;
      int end = start + "{@code".length();
      while (end < text.length() && depth > 0) {
        char each = text.charAt(end);
        depth += each == '{' ? 1 : each == '}' ? -1 : 0;
        end++;
      }
      var inside =
          text.substring(start + "{@code".length(), end - 1).strip().replaceAll("\\s+", " ");
      out.append(inside.contains("`") ? "`` " + inside + " ``" : "`" + inside + "`");
      at = end;
    }
  }
}
