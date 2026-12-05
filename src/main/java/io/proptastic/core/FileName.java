package io.proptastic.core;

import io.proptastic.Internal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The name of every file or folder named after a property, made from its id or its corpus key, one
 * that's safe on every system and never another property's (decision 90): {@code
 * bank.BankAccountTest_aTransferWithAFeeKeepsTheTotal__-64373114}. It's a readable part, then
 * {@code -} and the first 8 hex digits of the SHA-256 of the id exactly. A counterexample's file,
 * an event's, a corpus's folder and a search's kept inputs' folder are each this name, so there's
 * one rule to check and no store can drift from it.
 *
 * <ul>
 *   <li>The readable part keeps ASCII letters, digits, {@code .}, {@code _} and {@code -}, and
 *       writes {@code _} for anything else, a code point at a time, so no name holds a separator,
 *       {@code ..} as a step up, a control character or a character a system refuses.
 *   <li>It keeps the id's last {@value #LONGEST} characters at most, the end being where the test's
 *       name is, so with the hash and an extension a name is far under the 255 bytes systems allow.
 *   <li>It starts with {@code _} when it would start with {@code .}, which hides a file, or {@code
 *       -}, which a command reads as an option, or would be empty; and when its text before the
 *       first {@code .} is a name Windows keeps for a device, {@code CON}, {@code NUL}, {@code
 *       COM1} and the rest, in any case, which no file there may have, whatever its extension.
 *   <li>The hash tells apart ids the readable part can't, such as {@code a b} and {@code a_b}, or
 *       {@code Foo} and {@code foo} on a system that ignores case.
 * </ul>
 */
@Internal
public final class FileName {
  private FileName() {}

  /** The most characters of the id the readable part keeps. */
  static final int LONGEST = 80;

  private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");

  /** The names Windows keeps for devices, in upper case: no file may have one before a dot. */
  private static final Set<String> DEVICES = devices();

  /** The name for the property whose exact id is {@code id}, without an extension. */
  public static String of(String id) {
    var readable = UNSAFE.matcher(id).replaceAll("_");
    // every character left is ASCII, so its length counts the id's code points
    var length = readable.length();
    if (length > LONGEST) {
      readable = readable.substring(length - LONGEST);
    }
    if (readable.isEmpty() || readable.startsWith(".") || readable.startsWith("-")) {
      readable = "_" + readable;
    }
    var stem = readable.split("\\.", 2)[0];
    if (DEVICES.contains(stem.toUpperCase(Locale.ROOT))) {
      readable = "_" + readable;
    }
    return readable + "-" + hash(id);
  }

  /** The first 8 lower-case hex digits of the SHA-256 of {@code id}'s UTF-8 bytes. */
  private static String hash(String id) {
    try {
      var hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash, 0, 4);
    } catch (NoSuchAlgorithmException e) {
      // every JVM has SHA-256: the Java SE specification requires it
      throw new IllegalStateException(e);
    }
  }

  private static Set<String> devices() {
    var devices = new HashSet<>(Set.of("CON", "PRN", "AUX", "NUL"));
    for (int port = 0; port <= 9; port++) {
      devices.add("COM" + port);
      devices.add("LPT" + port);
    }
    return Set.copyOf(devices);
  }
}
