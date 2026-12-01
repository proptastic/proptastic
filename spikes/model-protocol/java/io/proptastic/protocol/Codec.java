package io.proptastic.protocol;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A protocol's two halves on proptastic's side: a try's values to the bytes on the wire, and a
 * reply's body back to an outcome and an answer. Every codec starts from {@code Json.plain}'s
 * values (records as maps of their components, in order), so they differ only in the encoding.
 */
interface Codec {
  String name();

  /** Whether replies come as lines (JSON) or frames. */
  boolean lines();

  /** The wire bytes for one try: a line with its newline, or a frame with its length. */
  byte[] request(List<@Nullable Object> plainValues);

  /** The outcome and the answer a reply's body says. */
  Reply reply(byte[] body, List<String> outcomes, boolean answerIsBoolean);

  record Reply(String outcome, @Nullable Object answer) {}
}
