package patterns;

// snippet: playlist-change
/** One thing a listener does to the playlist. */
sealed interface PlaylistChange permits AddSong, RemoveSong {
  void applyTo(Playlist playlist);
}
// end snippet
