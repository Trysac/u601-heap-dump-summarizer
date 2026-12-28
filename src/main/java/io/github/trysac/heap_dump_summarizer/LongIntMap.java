package io.github.trysac.heap_dump_summarizer;

import java.util.Arrays;

/** Open-addressing map from long to non-negative int; only alive while parsing. */
final class LongIntMap {
  private long[] keys;
  private int[] vals;
  private int size;
  private int mask;

  LongIntMap() {
    init(1024);
  }

  private void init(int capacity) {
    keys = new long[capacity];
    vals = new int[capacity];
    Arrays.fill(vals, -1);
    mask = capacity - 1;
  }

  private static int hash(long key) {
    long h = key * 0x9E3779B97F4A7C15L;
    return (int) (h >>> 32);
  }

  void put(long key, int value) {
    if ((size + 1) * 2 > keys.length) {
      grow();
    }
    int i = hash(key) & mask;
    while (vals[i] != -1) {
      if (keys[i] == key) {
        vals[i] = value;
        return;
      }
      i = (i + 1) & mask;
    }
    keys[i] = key;
    vals[i] = value;
    size++;
  }

  int get(long key) {
    int i = hash(key) & mask;
    while (vals[i] != -1) {
      if (keys[i] == key) {
        return vals[i];
      }
      i = (i + 1) & mask;
    }
    return -1;
  }

  private void grow() {
    long[] oldKeys = keys;
    int[] oldVals = vals;
    init(oldKeys.length * 2);
    size = 0;
    for (int i = 0; i < oldKeys.length; i++) {
      if (oldVals[i] != -1) {
        put(oldKeys[i], oldVals[i]);
      }
    }
  }
}
