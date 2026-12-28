package io.github.trysac.heap_dump_summarizer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/** Finds the objects that keep the most memory alive. */
public final class LeakSuspects {
  private LeakSuspects() {}

  /**
   * One leak suspect.
   *
   * @param node the object index
   * @param className the class name
   * @param retainedBytes the retained size
   * @param percent the share of the heap in percent
   * @param path the path from the root, for example {@code static LeakFixture.CACHE}
   */
  public record Suspect(
      int node, String className, long retainedBytes, double percent, List<String> path) {}

  /**
   * Finds suspects, biggest retained size first. A child that keeps at least 90 percent of what its
   * parent keeps is not reported separately.
   *
   * @param dump the dump
   * @param limit the maximum number of suspects, at least 1
   * @return the suspects
   */
  public static List<Suspect> find(HeapDump dump, int limit) {
    if (limit < 1) {
      throw new IllegalArgumentException("limit must be at least 1");
    }
    Dominators dom = dump.dominators();
    long total = dump.totalShallowBytes();
    int k = (int) Math.min(1_000_000L, limit * 8L);
    List<Suspect> out = new ArrayList<>();
    for (int node : topByRetained(dump, k)) {
      int parent = dom.idom(node);
      boolean nearlyAll =
          parent >= 0
              && parent < dump.objectCount()
              && !dump.isClassObject(parent)
              && dom.retained(node) * 10 >= dom.retained(parent) * 9;
      if (nearlyAll) {
        continue;
      }
      double pct = total == 0 ? 0.0 : 100.0 * dom.retained(node) / total;
      out.add(new Suspect(node, dump.className(node), dom.retained(node), pct, path(dump, node)));
      if (out.size() == limit) {
        break;
      }
    }
    return List.copyOf(out);
  }

  static List<Integer> topByRetained(HeapDump d, int k) {
    Dominators dom = d.dominators();
    Comparator<Integer> order =
        (a, b) -> {
          int c = Long.compare(dom.retained(a), dom.retained(b));
          return c != 0 ? c : Integer.compare(b, a);
        };
    PriorityQueue<Integer> queue = new PriorityQueue<>(k + 1, order);
    for (int i = 0; i < d.objectCount(); i++) {
      if (d.isClassObject(i) || !dom.reachable(i)) {
        continue;
      }
      queue.add(i);
      if (queue.size() > k) {
        queue.poll();
      }
    }
    List<Integer> out = new ArrayList<>(queue);
    out.sort(order.reversed());
    return out;
  }

  private static final class Bfs {
    final HeapDump d;
    final int[] parent;
    final int[] queue;
    int head;
    int tail;

    Bfs(HeapDump d) {
      this.d = d;
      this.parent = new int[d.objectCount()];
      Arrays.fill(parent, -2);
      this.queue = new int[d.objectCount()];
    }

    void seed(int i) {
      if (parent[i] == -2) {
        parent[i] = -1;
        queue[tail++] = i;
      }
    }

    void run() {
      while (head < tail) {
        int v = queue[head++];
        for (int e = d.edgeStart[v]; e < d.edgeStart[v + 1]; e++) {
          int w = d.edgeTarget[e];
          if (parent[w] == -2) {
            parent[w] = v;
            queue[tail++] = w;
          }
        }
      }
    }
  }

  private static List<String> path(HeapDump d, int target) {
    Bfs bfs = new Bfs(d);
    for (int i = 0; i < d.objectCount(); i++) {
      if (d.isClassObject(i)) {
        bfs.seed(i);
      }
    }
    bfs.run();
    if (bfs.parent[target] == -2) {
      for (int r : d.roots) {
        bfs.seed(r);
      }
      bfs.run();
    }
    List<String> out = new ArrayList<>();
    if (bfs.parent[target] == -2) {
      out.add(d.className(target));
      return out;
    }
    List<Integer> chain = new ArrayList<>();
    for (int v = target; v != -1; v = bfs.parent[v]) {
      chain.add(v);
    }
    Collections.reverse(chain);
    int start = 0;
    if (chain.size() > 1 && d.isClassObject(chain.get(0))) {
      out.add(staticLabel(d, chain.get(0), chain.get(1)));
      start = 1;
    }
    for (int i = start; i < chain.size(); i++) {
      out.add(d.className(chain.get(i)));
    }
    return out;
  }

  private static String staticLabel(HeapDump d, int src, int tgt) {
    ClassInfo c = d.classById.get(d.ids[src]);
    if (c != null) {
      for (int i = 0; i < c.staticValues.length; i++) {
        if (c.staticValues[i] == d.ids[tgt]) {
          return "static " + simpleName(c.name) + "." + c.staticNames[i];
        }
      }
    }
    return d.className(src);
  }

  private static String simpleName(String name) {
    String s = name.substring(name.lastIndexOf('.') + 1);
    return s.substring(s.lastIndexOf('$') + 1);
  }
}
