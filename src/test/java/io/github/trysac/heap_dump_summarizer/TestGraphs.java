package io.github.trysac.heap_dump_summarizer;

import java.util.Random;

/** Helpers that build small graphs for dominator tests. */
final class TestGraphs {
  private TestGraphs() {}

  static boolean[][] random(Random rnd, int n) {
    boolean[][] adj = new boolean[n][n];
    for (int i = 0; i < n; i++) {
      for (int j = 0; j < n; j++) {
        adj[i][j] = rnd.nextInt(4) == 0;
      }
    }
    return adj;
  }

  static Dominators compute(boolean[][] adj, long[] shallow) {
    int n = adj.length;
    int[] off = new int[n + 1];
    int count = 0;
    for (int i = 0; i < n; i++) {
      for (int j = 0; j < n; j++) {
        if (adj[i][j]) {
          count++;
        }
      }
      off[i + 1] = count;
    }
    int[] tg = new int[count];
    int w = 0;
    for (int i = 0; i < n; i++) {
      for (int j = 0; j < n; j++) {
        if (adj[i][j]) {
          tg[w++] = j;
        }
      }
    }
    return Dominators.compute(n, off, tg, 0, shallow);
  }
}
