package patterns;

// snippet: remove-song
record RemoveSong(String song) implements PlaylistChange {
  @Override
  public void applyTo(Playlist playlist) {
    playlist.remove(song);
  }
}
// end snippet
