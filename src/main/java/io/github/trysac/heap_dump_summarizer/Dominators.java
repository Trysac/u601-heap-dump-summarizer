package io.github.trysac.heap_dump_summarizer;

import java.util.Arrays;
import java.util.Objects;

/**
 * Dominator tree and retained sizes of a directed graph, computed with the iterative algorithm of
 * Cooper, Harvey and Kennedy. It uses no recursion, so graphs of any depth are safe.
 */
public final class Dominators {
  private final int root;
  private final int[] idom;
  private final long[] retained;
  private final boolean[] reached;

  private Dominators(int root, int[] idom, long[] retained, boolean[] reached) {
    this.root = root;
    this.idom = idom;
    this.retained = retained;
    this.reached = reached;
  }

  /**
   * Computes dominators over a graph in compressed form.
   *
   * @param nodeCount the number of nodes, at least 1
   * @param edgeOffsets {@code nodeCount + 1} offsets into {@code edgeTargets}
   * @param edgeTargets the edge targets
   * @param root the entry node
   * @param shallow the shallow size of each node
   * @return the dominators
   * @throws IllegalArgumentException when the arrays do not describe a valid graph
   */
  public static Dominators compute(
      int nodeCount, int[] edgeOffsets, int[] edgeTargets, int root, long[] shallow) {
    Objects.requireNonNull(edgeOffsets, "edgeOffsets");
    Objects.requireNonNull(edgeTargets, "edgeTargets");
    Objects.requireNonNull(shallow, "shallow");
    if (nodeCount < 1 || root < 0 || root >= nodeCount) {
      throw new IllegalArgumentException("invalid node count or root");
    }
    if (edgeOffsets.length != nodeCount + 1
        || shallow.length != nodeCount
        || edgeOffsets[nodeCount] != edgeTargets.length) {
      throw new IllegalArgumentException("array sizes do not match the graph");
    }
    int[] post = new int[nodeCount];
    int[] po = new int[nodeCount];
    boolean[] seen = new boolean[nodeCount];
    int[] stack = new int[nodeCount];
    int[] next = new int[nodeCount];
    int count = 0;
    int sp = 0;
    stack[sp++] = root;
    seen[root] = true;
    next[root] = edgeOffsets[root];
    while (sp > 0) {
      int v = stack[sp - 1];
      if (next[v] < edgeOffsets[v + 1]) {
        int w = edgeTargets[next[v]++];
        if (w < 0 || w >= nodeCount) {
          throw new IllegalArgumentException("edge target out of range");
        }
        if (!seen[w]) {
          seen[w] = true;
          next[w] = edgeOffsets[w];
          stack[sp++] = w;
        }
      } else {
        sp--;
        po[v] = count;
        post[count++] = v;
      }
    }
    int[] predStart = new int[nodeCount + 1];
    for (int v = 0; v < nodeCount; v++) {
      if (seen[v]) {
        for (int e = edgeOffsets[v]; e < edgeOffsets[v + 1]; e++) {
          predStart[edgeTargets[e] + 1]++;
        }
      }
    }
    for (int i = 0; i < nodeCount; i++) {
      predStart[i + 1] += predStart[i];
    }
    int[] fill = Arrays.copyOf(predStart, nodeCount);
    int[] preds = new int[predStart[nodeCount]];
    for (int v = 0; v < nodeCount; v++) {
      if (seen[v]) {
        for (int e = edgeOffsets[v]; e < edgeOffsets[v + 1]; e++) {
          preds[fill[edgeTargets[e]]++] = v;
        }
      }
    }
    int[] idom = new int[nodeCount];
    Arrays.fill(idom, -1);
    idom[root] = root;
    boolean changed = true;
    while (changed) {
      changed = false;
      for (int k = count - 2; k >= 0; k--) {
        int v = post[k];
        int candidate = -1;
        for (int e = predStart[v]; e < predStart[v + 1]; e++) {
          int p = preds[e];
          if (idom[p] != -1) {
            candidate = candidate == -1 ? p : intersect(idom, po, p, candidate);
          }
        }
        if (candidate != idom[v]) {
          idom[v] = candidate;
          changed = true;
        }
      }
    }
    long[] retained = new long[nodeCount];
    for (int k = 0; k < count; k++) {
      int v = post[k];
      retained[v] += shallow[v];
      if (v != root) {
        retained[idom[v]] += retained[v];
      }
    }
    return new Dominators(root, idom, retained, seen);
  }

  private static int intersect(int[] idom, int[] po, int first, int second) {
    int a = first;
    int b = second;
    while (a != b) {
      while (po[a] < po[b]) {
        a = idom[a];
      }
      while (po[b] < po[a]) {
        b = idom[b];
      }
    }
    return a;
  }

  /**
   * Returns the number of nodes.
   *
   * @return the node count
   */
  public int nodeCount() {
    return idom.length;
  }

  /**
   * Returns the entry node.
   *
   * @return the root
   */
  public int root() {
    return root;
  }

  /**
   * Tells whether a node can be reached from the root.
   *
   * @param node the node
   * @return true when reachable
   */
  public boolean reachable(int node) {
    return reached[Objects.checkIndex(node, reached.length)];
  }

  /**
   * Returns the immediate dominator.
   *
   * @param node the node
   * @return the parent in the dominator tree, or -1 for the root and unreachable nodes
   */
  public int idom(int node) {
    Objects.checkIndex(node, idom.length);
    return node == root ? -1 : idom[node];
  }

  /**
   * Returns the retained size: the shallow sizes of the node and everything it dominates.
   *
   * @param node the node
   * @return bytes, 0 for unreachable nodes
   */
  public long retained(int node) {
    return retained[Objects.checkIndex(node, retained.length)];
  }
}
