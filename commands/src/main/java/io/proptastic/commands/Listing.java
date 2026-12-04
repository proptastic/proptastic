package io.proptastic.commands;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** What a directory of the library's files holds, in order of name, as the CLI lists it. */
final class Listing {
  private Listing() {}

  /** The files in {@code dir} ending in {@code extension}; none when there's no such directory. */
  static List<Path> files(Path dir, String extension) {
    return listed(
        dir,
        path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(extension));
  }

  /** The directories in {@code dir}; none when there's no such directory. */
  static List<Path> dirs(Path dir) {
    return listed(dir, Files::isDirectory);
  }

  private static List<Path> listed(Path dir, Predicate<Path> kept) {
    try (Stream<Path> listed = Files.list(dir)) {
      return listed.filter(kept).sorted().toList();
    } catch (NoSuchFileException e) {
      return List.of();
    } catch (NotDirectoryException e) {
      throw Failure.unreadable(dir, "it isn't a directory");
    } catch (IOException e) {
      throw Failure.unreadable(dir, String.valueOf(e.getMessage()));
    }
  }
}
