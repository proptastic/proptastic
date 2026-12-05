package codec;

/** A file's header: how many blocks the file holds, and the size of each. */
public record Header(int blocks, int blockSize) {}
