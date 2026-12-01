package io.proptastic.protocol;

import java.util.Arrays;

/** A growable byte buffer, with the writes every binary codec needs. */
final class Bytes {
  byte[] data;
  int size;

  Bytes(int capacity) {
    data = new byte[capacity];
  }

  void put(int b) {
    if (size == data.length) {
      data = Arrays.copyOf(data, data.length * 2);
    }
    data[size++] = (byte) b;
  }

  void put(byte[] bytes, int from, int length) {
    if (size + length > data.length) {
      data = Arrays.copyOf(data, Math.max(data.length * 2, size + length));
    }
    System.arraycopy(bytes, from, data, size, length);
    size += length;
  }

  void putLe(long n, int width) {
    for (int k = 0; k < width; k++) {
      put((int) (n >>> (8 * k)));
    }
  }

  void putBe(long n, int width) {
    for (int k = width - 1; k >= 0; k--) {
      put((int) (n >>> (8 * k)));
    }
  }

  void putVarint(long n) {
    while ((n & ~0x7FL) != 0) {
      put((int) ((n & 0x7F) | 0x80));
      n >>>= 7;
    }
    put((int) n);
  }

  void setLe(int at, long n, int width) {
    for (int k = 0; k < width; k++) {
      data[at + k] = (byte) (n >>> (8 * k));
    }
  }

  byte[] toArray() {
    return Arrays.copyOf(data, size);
  }

  static long le(byte[] bytes, int at, int width) {
    long n = 0;
    for (int k = 0; k < width; k++) {
      n |= (bytes[at + k] & 0xFFL) << (8 * k);
    }
    return n;
  }

  static long be(byte[] bytes, int at, int width) {
    long n = 0;
    for (int k = 0; k < width; k++) {
      n = (n << 8) | (bytes[at + k] & 0xFFL);
    }
    return n;
  }

  /** A frame: four bytes of little-endian length, then the body. */
  static byte[] framed(Bytes body) {
    var out = new byte[body.size + 4];
    for (int k = 0; k < 4; k++) {
      out[k] = (byte) (body.size >>> (8 * k));
    }
    System.arraycopy(body.data, 0, out, 4, body.size);
    return out;
  }
}
