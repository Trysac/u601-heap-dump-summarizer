package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Random;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** Property tests of {@link Dominators}. */
class DominatorsPropertiesTest {

  @Property
  void rootRetainsEveryReachableNode(
      @ForAll @IntRange(min = 1, max = 12) int n, @ForAll long seed) {
    Random rnd = new Random(seed);
    boolean[][] adj = TestGraphs.random(rnd, n);
    long[] shallow = new long[n];
    for (int i = 0; i < n; i++) {
      shallow[i] = 1L + rnd.nextInt(50);
    }
    Dominators d = TestGraphs.compute(adj, shallow);
    long sum = 0;
    for (int v = 0; v < n; v++) {
      if (d.reachable(v)) {
        sum += shallow[v];
      }
    }
    assertEquals(sum, d.retained(0));
  }
}
