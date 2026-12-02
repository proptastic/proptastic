package patterns;

import static io.proptastic.Proptastic.*;
import static io.proptastic.bounds.Bounds.*;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.proptastic.Domain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** docs/patterns/invariant.mdx. */
class InvariantTest {
  @Tag("failing")
  // snippet: invariant
  @Test
  void aPlaylistNeverHoldsMoreThanFiveSongs() {
    forAll(lists(changes()).ofSize(atMost(20)))
        .check(
            changes -> {
              var playlist = new Playlist();

              for (var change : changes) {
                change.applyTo(playlist);

                var size = playlist.size();
                assertTrue(size <= 5, "the playlist holds " + size);
              }
            });
  }

  // end snippet

  // snippet: changes
  static Domain<PlaylistChange> changes() {
    return oneOf(domain(songs(), AddSong::new), domain(songs(), RemoveSong::new));
  }

  static Domain<String> songs() {
    return elements("Blackbird", "Yesterday");
  }

  // end snippet
}
