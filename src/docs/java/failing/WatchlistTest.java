package failing;

import static io.proptastic.Proptastic.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.proptastic.Domain;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/guides/when-a-write-fails.mdx: a save that fails part of the way through. */
class WatchlistTest {
  // snippet: failing-disk
  /** What the watchlist needs of a disk. Any call can fail. */
  interface Disk {
    void create(String file) throws IOException;

    void append(String file, String line) throws IOException;

    void rename(String from, String to) throws IOException;

    List<String> lines(String file);
  }

  // end snippet

  // snippet: failing-save-in-place
  /** Saves the watchlist, a symbol a line. */
  static void save(Disk disk, List<String> symbols) throws IOException {
    disk.create("watchlist");
    for (var symbol : symbols) {
      disk.append("watchlist", symbol);
    }
  }

  // end snippet

  // snippet: failing-fake-disk
  /** A disk in memory, one of whose calls fails. */
  static final class FlakyDisk implements Disk {
    private final Map<String, List<String>> files = new TreeMap<>();
    private int left = Integer.MAX_VALUE;

    /** Lets {@code calls} work, then fails one. */
    void failAfter(int calls) {
      left = calls;
    }

    private void call() throws IOException {
      if (left-- == 0) {
        throw new IOException("No space left on device");
      }
    }

    @Override
    public void create(String file) throws IOException {
      call();
      files.put(file, List.of());
    }

    @Override
    public void append(String file, String line) throws IOException {
      call();
      files.merge(file, List.of(line), WatchlistTest::joined);
    }

    @Override
    public void rename(String from, String to) throws IOException {
      call();
      files.put(to, files.remove(from));
    }

    @Override
    public List<String> lines(String file) {
      return files.getOrDefault(file, List.of());
    }
  }

  // end snippet

  private static <T> List<T> joined(List<T> first, List<T> then) {
    var both = new ArrayList<>(first);
    both.addAll(then);
    return List.copyOf(both);
  }

  @Tag("failing")
  // snippet: failing-property
  static final Domain<List<String>> LISTS = lists(elements("AAPL", "MSFT", "NVDA"));

  @Test
  void aFailedSaveKeepsTheOldList() {
    forAll(LISTS, LISTS, integers().atLeast(0).atMost(9))
        .check((old, updated, worked) -> {
          var disk = new FlakyDisk();
          save(disk, old);

          disk.failAfter(worked);
          boolean failed = false;
          try {
            save(disk, updated);
          } catch (IOException full) {
            failed = true;
          }

          assertEquals(failed ? old : updated, disk.lines("watchlist"));
        });
  }

  // end snippet

  // snippet: failing-save-beside
  /** Saves beside the watchlist, then puts the whole of it in place. */
  static void saveWhole(Disk disk, List<String> symbols) throws IOException {
    disk.create("watchlist.new");
    for (var symbol : symbols) {
      disk.append("watchlist.new", symbol);
    }
    disk.rename("watchlist.new", "watchlist");
  }

  // end snippet

  // snippet: failing-whole-property
  @Test
  void aFailedSaveOfTheWholeKeepsTheOldList() {
    forAll(LISTS, LISTS, integers().atLeast(0).atMost(9))
        .check((old, updated, worked) -> {
          var disk = new FlakyDisk();
          saveWhole(disk, old);

          disk.failAfter(worked);
          boolean failed = false;
          try {
            saveWhole(disk, updated);
          } catch (IOException full) {
            failed = true;
          }

          require(25, failed, "the save failed");
          assertEquals(failed ? old : updated, disk.lines("watchlist"));
        });
  }
  // end snippet
}
