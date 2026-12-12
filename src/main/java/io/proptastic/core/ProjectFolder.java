package io.proptastic.core;

import io.proptastic.Internal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import org.jspecify.annotations.Nullable;

/**
 * The project's {@code .proptastic/} folder, where the corpus, proposals and a search's kept inputs
 * go. The first time proptastic makes it, it writes a {@code .gitignore} there that leaves out
 * {@code fuzz/}, a search's working inputs, and {@code corpus/}, a cache, so nobody commits them by
 * accident; the proposals stay where git sees them. A {@code .gitignore} already there is never
 * touched, and once the folder exists, none is written again: a person who deleted it meant to
 * (decisions 97, 175).
 */
@Internal
public final class ProjectFolder {
  private ProjectFolder() {}

  /** The folder's name. */
  public static final String NAME = ".proptastic";

  /** What the {@code .gitignore} says, as the contract's {@code gitignore.text} has it. */
  public static final String GITIGNORE =
      """
      # Written by proptastic when it made this folder. It's yours: edit or delete it.
      # fuzz/ holds the inputs a search kept to start the next one from: a cache.
      # corpus/ is a cache too, so it isn't committed: machines each grow their own.
      # Remove its line to commit it. proposals.yaml is meant to be seen by git.
      fuzz/
      corpus/
      """;

  /**
   * Makes {@code dir} and the folders above it, as {@link Files#createDirectories} does; when one
   * of them is a {@code .proptastic} folder this makes, it gets the {@code .gitignore}.
   */
  public static void createDirectories(Path dir) throws IOException {
    var home = home(dir);
    if (home != null && !Files.isDirectory(home)) {
      Files.createDirectories(home);
      ignoreFuzz(home);
    }
    Files.createDirectories(dir);
  }

  /** {@code dir}, or the nearest folder above it, named {@code .proptastic}; null if none is. */
  private static @Nullable Path home(Path dir) {
    for (var at = dir.toAbsolutePath().normalize(); at != null; at = at.getParent()) {
      var name = at.getFileName();
      if (name != null && name.toString().equals(NAME)) {
        return at;
      }
    }
    return null;
  }

  /**
   * Writes the {@code .gitignore} in {@code home}, unless one is there, as another run's may be.
   */
  private static void ignoreFuzz(Path home) {
    try {
      Files.writeString(
          home.resolve(".gitignore"),
          GITIGNORE,
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE_NEW,
          StandardOpenOption.WRITE);
    } catch (FileAlreadyExistsException e) {
      // another process made the folder at the same moment, and wrote it first
    } catch (IOException e) {
      // a .gitignore that can't be written never stops the corpus or a search
    }
  }
}
