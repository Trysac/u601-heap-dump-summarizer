package io.github.trysac.heap_dump_summarizer;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * An indexed heap dump. Object data stays in the memory-mapped file; only primitive arrays with
 * ids, classes, shallow sizes, file offsets and references are kept in memory. Not thread-safe.
 */
public final class HeapDump {
  private static final int MAX_DEPTH = 1000;

  /**
   * Totals of one class.
   *
   * @param name the class name
   * @param instances the number of instances
   * @param shallowBytes the sum of the shallow sizes
   */
  public record ClassStat(String name, long instances, long shallowBytes) {}

  final ByteBuffer buffer;
  final int idSize;
  final long[] ids;
  final int[] classIdx;
  final int[] shallow;
  final int[] offsets;
  final int[] edgeStart;
  final int[] edgeTarget;
  final int[] roots;
  final List<ClassInfo> classes;
  final Map<Long, ClassInfo> classById;
  private Dominators cached;

  HeapDump(
      ByteBuffer buffer,
      int idSize,
      long[] ids,
      int[] classIdx,
      int[] shallow,
      int[] offsets,
      int[] edgeStart,
      int[] edgeTarget,
      int[] roots,
      List<ClassInfo> classes,
      Map<Long, ClassInfo> classById) {
    this.buffer = buffer;
    this.idSize = idSize;
    this.ids = ids;
    this.classIdx = classIdx;
    this.shallow = shallow;
    this.offsets = offsets;
    this.edgeStart = edgeStart;
    this.edgeTarget = edgeTarget;
    this.roots = roots;
    this.classes = classes;
    this.classById = classById;
  }

  static long readId(ByteBuffer b, int pos, int idSize) {
    return idSize == 4 ? b.getInt(pos) & 0xFFFFFFFFL : b.getLong(pos);
  }

  /**
   * Returns the identifier size of the dump.
   *
   * @return 4 or 8
   */
  public int idSize() {
    return idSize;
  }

  /**
   * Returns the number of objects, class objects included.
   *
   * @return the object count
   */
  public int objectCount() {
    return ids.length;
  }

  /**
   * Returns the sum of all shallow sizes.
   *
   * @return bytes
   */
  public long totalShallowBytes() {
    long total = 0;
    for (int s : shallow) {
      total += s;
    }
    return total;
  }

  /**
   * Returns the bytes held by the in-memory index.
   *
   * @return bytes of the index arrays
   */
  public long indexBytes() {
    return 8L * ids.length
        + 4L * classIdx.length
        + 4L * shallow.length
        + 4L * offsets.length
        + 4L * edgeStart.length
        + 4L * edgeTarget.length
        + 4L * roots.length;
  }

  /**
   * Returns the index bytes per object.
   *
   * @return bytes per object, 0 for an empty dump
   */
  public double bytesPerObject() {
    return ids.length == 0 ? 0.0 : (double) indexBytes() / ids.length;
  }

  /**
   * Finds an object by its dump identifier with a linear scan.
   *
   * @param id the identifier
   * @return the object index, or -1 when absent
   */
  public int indexOfId(long id) {
    for (int i = 0; i < ids.length; i++) {
      if (ids[i] == id) {
        return i;
      }
    }
    return -1;
  }

  /**
   * Tells whether an object is a class object.
   *
   * @param node the object index
   * @return true for class objects
   */
  public boolean isClassObject(int node) {
    return classIdx[node] < 0;
  }

  /**
   * Returns the class name of an object; class objects are named {@code class Name}.
   *
   * @param node the object index
   * @return the readable name
   */
  public String className(int node) {
    if (classIdx[node] < 0) {
      ClassInfo c = classById.get(ids[node]);
      return "class " + (c == null ? "<unknown>" : c.name);
    }
    return classes.get(classIdx[node]).name;
  }

  /**
   * Returns the shallow size of an object.
   *
   * @param node the object index
   * @return bytes
   */
  public long shallowSize(int node) {
    return shallow[node];
  }

  /**
   * Returns per-class totals, biggest shallow size first.
   *
   * @return the statistics
   */
  public List<ClassStat> classStats() {
    long[] count = new long[classes.size()];
    long[] bytes = new long[classes.size()];
    for (int i = 0; i < ids.length; i++) {
      int c = classIdx[i];
      if (c >= 0) {
        count[c]++;
        bytes[c] += shallow[i];
      }
    }
    List<ClassStat> out = new ArrayList<>();
    for (int c = 0; c < count.length; c++) {
      if (count[c] > 0) {
        out.add(new ClassStat(classes.get(c).name, count[c], bytes[c]));
      }
    }
    out.sort(
        Comparator.comparingLong(ClassStat::shallowBytes)
            .reversed()
            .thenComparing(ClassStat::name));
    return List.copyOf(out);
  }

  /**
   * Counts the instances of a class.
   *
   * @param className the readable class name
   * @return the number of instances
   */
  public long instanceCount(String className) {
    long total = 0;
    for (int i = 0; i < ids.length; i++) {
      if (classIdx[i] >= 0 && classes.get(classIdx[i]).name.equals(className)) {
        total++;
      }
    }
    return total;
  }

  /**
   * Computes (once) the dominator tree from all roots; the super root is node {@code
   * objectCount()}.
   *
   * @return the dominators
   */
  public Dominators dominators() {
    if (cached == null) {
      int n = ids.length;
      int[] off = new int[n + 2];
      int[] tg = new int[edgeTarget.length + roots.length];
      System.arraycopy(edgeStart, 0, off, 0, n + 1);
      System.arraycopy(edgeTarget, 0, tg, 0, edgeTarget.length);
      System.arraycopy(roots, 0, tg, edgeTarget.length, roots.length);
      off[n + 1] = tg.length;
      long[] sh = new long[n + 1];
      for (int i = 0; i < n; i++) {
        sh[i] = shallow[i];
      }
      cached = Dominators.compute(n + 1, off, tg, n, sh);
    }
    return cached;
  }

  /**
   * Reads the contents of {@code java.lang.String} instances; control characters become '?'.
   *
   * @param limit the maximum number of strings
   * @param maxChars the maximum characters of each string
   * @return the decoded strings
   */
  public List<String> strings(int limit, int maxChars) {
    List<String> out = new ArrayList<>();
    for (int i = 0; i < ids.length && out.size() < limit; i++) {
      if (classIdx[i] >= 0 && classes.get(classIdx[i]).name.equals("java.lang.String")) {
        String s = decodeString(i, maxChars);
        if (s != null) {
          out.add(s);
        }
      }
    }
    return out;
  }

  private static char clean(char c) {
    return Character.isISOControl(c) ? '?' : c;
  }

  private String decodeString(int node, int maxChars) {
    int p = offsets[node] + 1 + idSize + 4 + idSize;
    int end = p + 4 + (int) (buffer.getInt(p) & 0xFFFFFFFFL);
    int pos = p + 4;
    long valueId = 0;
    int coder = 0;
    ClassInfo k = classes.get(classIdx[node]);
    int depth = 0;
    while (k != null && depth++ < MAX_DEPTH) {
      boolean isString = k.name.equals("java.lang.String");
      for (int i = 0; i < k.fieldTypes.length; i++) {
        int t = k.fieldTypes[i];
        int size = HprofParser.typeSize(t, idSize);
        if (pos + size > end) {
          return null;
        }
        if (isString && t == 2 && k.fieldNames[i].equals("value")) {
          valueId = readId(buffer, pos, idSize);
        } else if (isString && t == 8 && k.fieldNames[i].equals("coder")) {
          coder = buffer.get(pos);
        }
        pos += size;
      }
      k = classById.get(k.superId);
    }
    int a = indexOfId(valueId);
    if (a < 0 || buffer.get(offsets[a]) != 0x23) {
      return null;
    }
    int q = offsets[a] + 1 + idSize + 4;
    int len = buffer.getInt(q);
    int type = buffer.get(q + 4);
    int d = q + 5;
    StringBuilder sb = new StringBuilder();
    if (type == 5) {
      for (int i = 0; i < len && sb.length() < maxChars; i++) {
        sb.append(clean(buffer.getChar(d + 2 * i)));
      }
    } else if (type == 8 && coder == 0) {
      for (int i = 0; i < len && sb.length() < maxChars; i++) {
        sb.append(clean((char) (buffer.get(d + i) & 0xFF)));
      }
    } else if (type == 8) {
      for (int i = 0; i + 1 < len && sb.length() < maxChars; i += 2) {
        int lo = buffer.get(d + i) & 0xFF;
        int hi = buffer.get(d + i + 1) & 0xFF;
        sb.append(clean((char) (lo | (hi << 8))));
      }
    } else {
      return null;
    }
    return sb.toString();
  }
}
