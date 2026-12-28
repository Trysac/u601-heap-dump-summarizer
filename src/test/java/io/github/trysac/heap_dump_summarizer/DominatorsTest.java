package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Tests of {@link Dominators}. */
class DominatorsTest {

  @Test
  @DisplayName("dominators of the fixed graph")
  void dominatorsOfTheFixedGraph() {
    // 0 is the root, 1 is A, 2 is B, 3 is C, 4 is D.
    boolean[][] adj = new boolean[5][5];
    adj[0][1] = true;
    adj[1][2] = true;
    adj[1][3] = true;
    adj[2][4] = true;
    adj[3][4] = true;
    long[] shallow = {0, 8, 16, 24, 32};
    Dominators d = TestGraphs.compute(adj, shallow);
    assertEquals(1, d.idom(4));
    assertEquals(0, d.idom(1));
    assertEquals(-1, d.idom(0));
    assertEquals(80, d.retained(1));
    assertEquals(16, d.retained(2));
    assertEquals(5, d.nodeCount());
    assertEquals(0, d.root());
  }

  private static boolean[] reach(boolean[][] adj, int removed) {
    int n = adj.length;
    boolean[] seen = new boolean[n];
    if (removed == 0) {
      return seen;
    }
    int[] stack = new int[n];
    int sp = 0;
    stack[sp++] = 0;
    seen[0] = true;
    while (sp > 0) {
      int v = stack[--sp];
      for (int w = 0; w < n; w++) {
        if (adj[v][w] && w != removed && !seen[w]) {
          seen[w] = true;
          stack[sp++] = w;
        }
      }
    }
    return seen;
  }

  @Test
  void randomGraphsMatchTheNaiveVersion() {
    Random rnd = new Random(42);
    for (int round = 0; round < 500; round++) {
      int n = 1 + rnd.nextInt(12);
      boolean[][] adj = TestGraphs.random(rnd, n);
      long[] shallow = new long[n];
      for (int i = 0; i < n; i++) {
        shallow[i] = 1L + rnd.nextInt(100);
      }
      Dominators d = TestGraphs.compute(adj, shallow);
      boolean[] base = reach(adj, -1);
      boolean[][] dom = new boolean[n][n];
      for (int x = 0; x < n; x++) {
        boolean[] without = reach(adj, x);
        for (int v = 0; v < n; v++) {
          dom[x][v] = base[v] && base[x] && (x == v || !without[v]);
        }
      }
      for (int v = 0; v < n; v++) {
        assertEquals(base[v], d.reachable(v));
        int best = -1;
        int bestCount = -1;
        long sum = 0;
        for (int x = 0; x < n; x++) {
          if (dom[v][x]) {
            sum += shallow[x];
          }
          if (x != v && dom[x][v]) {
            int count = 0;
            for (int u = 0; u < n; u++) {
              if (dom[u][x]) {
                count++;
              }
            }
            if (count > bestCount) {
              bestCount = count;
              best = x;
            }
          }
        }
        assertEquals(sum, d.retained(v));
        assertEquals(base[v] ? best : -1, d.idom(v));
      }
    }
  }

  @Test
  @DisplayName("200,000 nodes end without StackOverflowError")
  void aLinkedListOf200000NodesDoesNotOverflowTheStack() {
    int n = 200_000;
    int[] off = new int[n + 1];
    int[] tg = new int[n - 1];
    long[] shallow = new long[n];
    for (int i = 0; i < n; i++) {
      off[i] = Math.min(i, n - 1);
      shallow[i] = 1;
      if (i < n - 1) {
        tg[i] = i + 1;
      }
    }
    off[n] = n - 1;
    Dominators d = Dominators.compute(n, off, tg, 0, shallow);
    assertEquals(n, d.retained(0));
    assertEquals(n - 2, d.idom(n - 1));
  }

  @Test
  void unreachableNodesHaveNoDominator() {
    Dominators d = TestGraphs.compute(new boolean[2][2], new long[] {1, 1});
    assertFalse(d.reachable(1));
    assertTrue(d.reachable(0));
    assertEquals(-1, d.idom(1));
    assertEquals(0, d.retained(1));
    assertThrows(IndexOutOfBoundsException.class, () -> d.idom(5));
  }

  @Test
  void rejectsInvalidGraphs() {
    assertThrows(
        IllegalArgumentException.class,
        () -> Dominators.compute(0, new int[1], new int[0], 0, new long[0]));
    assertThrows(
        IllegalArgumentException.class,
        () -> Dominators.compute(1, new int[2], new int[0], 1, new long[1]));
    assertThrows(
        IllegalArgumentException.class,
        () -> Dominators.compute(2, new int[2], new int[0], 0, new long[2]));
    assertThrows(
        IllegalArgumentException.class,
        () -> Dominators.compute(1, new int[] {0, 1}, new int[] {7}, 0, new long[1]));
  }
}
