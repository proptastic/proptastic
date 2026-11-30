package patterns;

// snippet: add-song
record AddSong(String song) implements PlaylistChange {
  @Override
  public void applyTo(Playlist playlist) {
    playlist.add(song);
  }
}
// end snippet
