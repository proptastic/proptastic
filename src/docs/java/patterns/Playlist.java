package patterns;

import java.util.ArrayList;
import java.util.List;

/** Songs queued to play next, at most five. */
final class Playlist {
  static final int LIMIT = 5;

  private final List<String> songs = new ArrayList<>();

  // snippet: playlist
  void add(String song) {
    if (songs.size() <= LIMIT) {
      songs.add(song);
    }
  }

  void remove(String song) {
    songs.remove(song);
  }

  int size() {
    return songs.size();
  }

  // end snippet
}
