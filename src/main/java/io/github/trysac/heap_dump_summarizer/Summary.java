package io.github.trysac.heap_dump_summarizer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A plain-text or JSON report of a heap dump. String contents are included only on request. */
public final class Summary {
  /**
   * One large object.
   *
   * @param className the class name
   * @param shallowBytes the shallow size
   * @param retainedBytes the retained size
   */
  public record ObjectInfo(String className, long shallowBytes, long retainedBytes) {}

  private final int objects;
  private final long totalShallow;
  private final double bytesPerObject;
  private final List<HeapDump.ClassStat> classes;
  private final List<ObjectInfo> topObjects;
  private final List<LeakSuspects.Suspect> suspects;
  private final List<String> strings;
  private final boolean showStrings;

  private Summary(
      HeapDump dump,
      List<HeapDump.ClassStat> classes,
      List<ObjectInfo> topObjects,
      List<LeakSuspects.Suspect> suspects,
      List<String> strings,
      boolean showStrings) {
    this.objects = dump.objectCount();
    this.totalShallow = dump.totalShallowBytes();
    this.bytesPerObject = dump.bytesPerObject();
    this.classes = classes;
    this.topObjects = topObjects;
    this.suspects = suspects;
    this.strings = strings;
    this.showStrings = showStrings;
  }

  /**
   * Builds the summary.
   *
   * @param dump the dump
   * @param top how many entries each list holds, at least 1
   * @param showStrings whether to include the first 80 characters of some strings
   * @return the summary
   */
  public static Summary of(HeapDump dump, int top, boolean showStrings) {
    if (top < 1) {
      throw new IllegalArgumentException("top must be at least 1");
    }
    List<HeapDump.ClassStat> all = dump.classStats();
    List<HeapDump.ClassStat> classes = List.copyOf(all.subList(0, Math.min(top, all.size())));
    Dominators dom = dump.dominators();
    List<ObjectInfo> objs = new ArrayList<>();
    for (int node : LeakSuspects.topByRetained(dump, top)) {
      objs.add(new ObjectInfo(dump.className(node), dump.shallowSize(node), dom.retained(node)));
    }
    List<LeakSuspects.Suspect> suspects = LeakSuspects.find(dump, Math.min(top, 5));
    List<String> strings = showStrings ? dump.strings(top, 80) : List.of();
    return new Summary(dump, classes, List.copyOf(objs), suspects, strings, showStrings);
  }

  /**
   * Returns the biggest classes.
   *
   * @return the class totals
   */
  public List<HeapDump.ClassStat> topClasses() {
    return classes;
  }

  /**
   * Returns the objects with the biggest retained size.
   *
   * @return the objects
   */
  public List<ObjectInfo> topObjects() {
    return topObjects;
  }

  /**
   * Returns the leak suspects.
   *
   * @return the suspects
   */
  public List<LeakSuspects.Suspect> suspects() {
    return suspects;
  }

  /**
   * Returns the string samples, empty unless requested.
   *
   * @return the strings
   */
  public List<String> strings() {
    return strings;
  }

  /**
   * Renders the report as plain text.
   *
   * @return the text
   */
  public String toText() {
    StringBuilder sb = new StringBuilder();
    sb.append("Heap dump summary\n");
    sb.append("Objects: ").append(objects).append('\n');
    sb.append("Shallow bytes: ").append(totalShallow).append('\n');
    sb.append(String.format(Locale.ROOT, "Index bytes per object: %.1f\n", bytesPerObject));
    sb.append("Top classes by shallow size:\n");
    for (HeapDump.ClassStat c : classes) {
      sb.append(
          String.format(
              Locale.ROOT,
              "  %s: %d instances, %d bytes\n",
              c.name(),
              c.instances(),
              c.shallowBytes()));
    }
    sb.append("Top objects by retained size:\n");
    for (ObjectInfo o : topObjects) {
      sb.append(
          String.format(
              Locale.ROOT,
              "  %s: shallow %d, retained %d\n",
              o.className(),
              o.shallowBytes(),
              o.retainedBytes()));
    }
    sb.append("Leak suspects:\n");
    for (LeakSuspects.Suspect s : suspects) {
      sb.append(
          String.format(
              Locale.ROOT,
              "  %s: retained %d (%.1f%% of the heap) via %s\n",
              s.className(),
              s.retainedBytes(),
              s.percent(),
              String.join(" -> ", s.path())));
    }
    if (showStrings) {
      sb.append("Strings:\n");
      for (String s : strings) {
        sb.append("  ").append(s).append('\n');
      }
    }
    return sb.toString();
  }

  /**
   * Renders the report as JSON.
   *
   * @return the JSON text
   */
  public String toJson() {
    StringBuilder sb = new StringBuilder("{");
    sb.append("\"objects\":").append(objects);
    sb.append(",\"totalShallowBytes\":").append(totalShallow);
    sb.append(String.format(Locale.ROOT, ",\"bytesPerObject\":%.2f", bytesPerObject));
    sb.append(",\"classes\":[");
    for (int i = 0; i < classes.size(); i++) {
      HeapDump.ClassStat c = classes.get(i);
      sb.append(i == 0 ? "" : ",");
      sb.append("{\"name\":").append(quote(c.name()));
      sb.append(",\"instances\":").append(c.instances());
      sb.append(",\"shallowBytes\":").append(c.shallowBytes()).append('}');
    }
    sb.append("],\"topObjects\":[");
    for (int i = 0; i < topObjects.size(); i++) {
      ObjectInfo o = topObjects.get(i);
      sb.append(i == 0 ? "" : ",");
      sb.append("{\"class\":").append(quote(o.className()));
      sb.append(",\"shallowBytes\":").append(o.shallowBytes());
      sb.append(",\"retainedBytes\":").append(o.retainedBytes()).append('}');
    }
    sb.append("],\"leakSuspects\":[");
    for (int i = 0; i < suspects.size(); i++) {
      LeakSuspects.Suspect s = suspects.get(i);
      sb.append(i == 0 ? "" : ",");
      sb.append("{\"class\":").append(quote(s.className()));
      sb.append(",\"retainedBytes\":").append(s.retainedBytes());
      sb.append(String.format(Locale.ROOT, ",\"percent\":%.2f", s.percent()));
      sb.append(",\"path\":[");
      for (int j = 0; j < s.path().size(); j++) {
        sb.append(j == 0 ? "" : ",").append(quote(s.path().get(j)));
      }
      sb.append("]}");
    }
    sb.append(']');
    if (showStrings) {
      sb.append(",\"strings\":[");
      for (int i = 0; i < strings.size(); i++) {
        sb.append(i == 0 ? "" : ",").append(quote(strings.get(i)));
      }
      sb.append(']');
    }
    return sb.append('}').toString();
  }

  static String quote(String s) {
    StringBuilder sb = new StringBuilder("\"");
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> sb.append("\\\"");
        case '\\' -> sb.append("\\\\");
        case '\n' -> sb.append("\\n");
        case '\r' -> sb.append("\\r");
        case '\t' -> sb.append("\\t");
        default -> {
          if (c < 0x20) {
            sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
          } else {
            sb.append(c);
          }
        }
      }
    }
    return sb.append('"').toString();
  }
}
