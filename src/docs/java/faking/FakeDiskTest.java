package faking;

import static io.proptastic.Proptastic.*;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.APPEND;
import static java.nio.file.StandardOpenOption.CREATE;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Steps;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/testing-a-fake.mdx: a fake disk and a real one, taking the same steps. */
class FakeDiskTest {
  // snippet: faking-disk
  /** What the watchlist needs of a disk. */
  interface Disk {
    void create(String file) throws IOException;

    void append(String file, String line) throws IOException;

    void rename(String from, String to) throws IOException;

    List<String> lines(String file) throws IOException;
  }

  // end snippet

  // snippet: faking-fake
  /** A disk in memory, for fast tests. */
  static class FakeDisk implements Disk {
    final Map<String, List<String>> files = new TreeMap<>();

    @Override
    public void create(String file) {
      files.put(file, new ArrayList<>());
    }

    @Override
    public void append(String file, String line) {
      files.computeIfAbsent(file, name -> new ArrayList<>()).add(line);
    }

    @Override
    public void rename(String from, String to) throws IOException {
      files.put(to, files.remove(from));
    }

    @Override
    public List<String> lines(String file) {
      var lines = files.get(file);
      return lines == null ? List.of() : lines;
    }

    @Override
    public String toString() {
      return files.toString();
    }
  }

  // end snippet

  // snippet: faking-real
  /** A folder on the real disk. */
  record RealDisk(Path folder) implements Disk {
    @Override
    public void create(String file) throws IOException {
      Files.write(folder.resolve(file), List.of());
    }

    @Override
    public void append(String file, String line) throws IOException {
      Files.write(folder.resolve(file), List.of(line), CREATE, APPEND);
    }

    @Override
    public void rename(String from, String to) throws IOException {
      Files.move(folder.resolve(from), folder.resolve(to), REPLACE_EXISTING);
    }

    @Override
    public List<String> lines(String file) throws IOException {
      var path = folder.resolve(file);
      return Files.exists(path) ? Files.readAllLines(path) : List.of();
    }

    @Override
    public String toString() {
      return "a folder";
    }
  }

  // end snippet

  // snippet: faking-both
  static final List<String> FILES = List.of("watchlist", "watchlist.new");

  /** One call on a disk. */
  interface Call {
    void on(Disk disk) throws IOException;
  }

  /** A real disk and a fake one, given the same calls. */
  record Both(Disk real, Disk fake) {
    /** Makes the call on each, and checks a caller couldn't tell them apart. */
    void check(Call call) throws IOException {
      assertEquals(said(call, real), said(call, fake));
      for (var file : FILES) {
        assertEquals(real.lines(file), fake.lines(file), file);
      }
    }

    private static String said(Call call, Disk disk) {
      try {
        call.on(disk);
        return "worked";
      } catch (IOException refused) {
        return "refused";
      }
    }
  }

  // end snippet

  /** A real disk in a folder of its own, beside {@code fake}. */
  static Both beside(Disk fake) {
    try {
      var disks = Files.createDirectories(Path.of("build/tmp/disks"));
      return new Both(new RealDisk(Files.createTempDirectory(disks, "disk")), fake);
    } catch (IOException full) {
      throw new UncheckedIOException(full);
    }
  }

  // snippet: faking-steps
  /** The calls to make on both disks. */
  static Steps<Both> calls(Steps<Both> disks) {
    var files = elements(FILES);
    var symbols = elements("AAPL", "MSFT", "NVDA");
    return disks
        .step(
            "create",
            files,
            (both, file) -> {
              both.check(disk -> disk.create(file));
            })
        .step(
            "append",
            files,
            symbols,
            (both, file, symbol) -> {
              both.check(disk -> disk.append(file, symbol));
            })
        .step(
            "rename",
            files,
            files,
            (both, from, to) -> {
              both.check(disk -> disk.rename(from, to));
            });
  }

  // end snippet

  @Tag("failing")
  // snippet: faking-property
  @Test
  void theFakeDoesWhatTheRealDiskDoes() {
    forAll(calls(steps(() -> beside(new FakeDisk())))).check();
  }

  // end snippet

  /** The fake, refusing what a real disk refuses. */
  static final class FixedDisk extends FakeDisk {
    // snippet: faking-fixed
    @Override
    public void rename(String from, String to) throws IOException {
      if (!files.containsKey(from)) {
        throw new NoSuchFileException(from);
      }
      files.put(to, files.remove(from));
    }
    // end snippet
  }

  @Test
  void theFixedFakeDoesWhatTheRealDiskDoes() {
    forAll(calls(steps(() -> beside(new FixedDisk())))).check();
  }
}
