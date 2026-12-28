package io.github.trysac.heap_dump_summarizer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Parser for HPROF heap dumps (header {@code JAVA PROFILE 1.0.2}). The file is memory-mapped and
 * read in two passes (strings and classes, then objects), so object data stays on disk.
 */
public final class HprofParser {
  /** Largest accepted file in bytes (a mapped buffer holds at most 2 GiB). */
  public static final long MAX_FILE_BYTES = Integer.MAX_VALUE;

  private static final byte[] MAGIC = "JAVA PROFILE 1.0.2\0".getBytes(StandardCharsets.US_ASCII);
  private static final int MAX_NAME_BYTES = 1024;
  private static final int MAX_SUPER_DEPTH = 1000;
  private static final String[] PRIM_NAMES = {
    "", "", "", "", "boolean", "char", "float", "double", "byte", "short", "int", "long"
  };

  private static final class IntList {
    int[] a = new int[16];
    int n;

    void add(int v) {
      if (n == a.length) {
        a = Arrays.copyOf(a, n * 2);
      }
      a[n++] = v;
    }

    int[] toArray() {
      return Arrays.copyOf(a, n);
    }
  }

  private static final class LongList {
    long[] a = new long[16];
    int n;

    void add(long v) {
      if (n == a.length) {
        a = Arrays.copyOf(a, n * 2);
      }
      a[n++] = v;
    }

    long[] toArray() {
      return Arrays.copyOf(a, n);
    }
  }

  private final ByteBuffer buf;
  private final int limit;
  private int pos;
  private int segEnd;
  private int idSize;
  private boolean second;
  private final Map<Long, Long> strings = new HashMap<>();
  private final Map<Long, ClassInfo> classById = new HashMap<>();
  private final List<ClassInfo> classes = new ArrayList<>();
  private final int[] primClass = new int[12];
  private final LongList ids = new LongList();
  private final IntList cls = new IntList();
  private final IntList shallow = new IntList();
  private final IntList offsets = new IntList();
  private final IntList edgeSrc = new IntList();
  private final LongList edgeTgt = new LongList();
  private final LongList rootIds = new LongList();
  private final LongIntMap index = new LongIntMap();

  private HprofParser(ByteBuffer buf) {
    this.buf = buf;
    this.limit = buf.limit();
    this.segEnd = limit;
    Arrays.fill(primClass, -1);
  }

  /**
   * Parses a dump file; the file is mapped, not read into memory.
   *
   * @param file the {@code .hprof} file, at most {@link #MAX_FILE_BYTES} bytes
   * @return the indexed dump
   * @throws IOException when the file cannot be read
   * @throws HprofFormatException when the content is not a valid dump
   */
  public static HeapDump parse(Path file) throws IOException {
    try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
      long size = ch.size();
      if (size > MAX_FILE_BYTES) {
        throw new HprofFormatException("file is larger than the 2 GiB limit", -1, 0);
      }
      return new HprofParser(ch.map(FileChannel.MapMode.READ_ONLY, 0, size)).run();
    }
  }

  /**
   * Parses a dump held in memory.
   *
   * @param data the bytes of a dump
   * @return the indexed dump
   * @throws HprofFormatException when the content is not a valid dump
   */
  public static HeapDump parse(byte[] data) {
    return new HprofParser(ByteBuffer.wrap(Objects.requireNonNull(data)).asReadOnlyBuffer()).run();
  }

  static int typeSize(int type, int idSize) {
    return switch (type) {
      case 2 -> idSize;
      case 4, 8 -> 1;
      case 5, 9 -> 2;
      case 6, 10 -> 4;
      case 7, 11 -> 8;
      default -> -1;
    };
  }

  static String pretty(String raw) {
    int dims = 0;
    while (dims < raw.length() && raw.charAt(dims) == '[') {
      dims++;
    }
    if (dims == 0) {
      return raw.replace('/', '.');
    }
    String base;
    if (dims >= raw.length()) {
      base = "?";
    } else if (raw.charAt(dims) == 'L') {
      int end = raw.endsWith(";") ? raw.length() - 1 : raw.length();
      base = raw.substring(Math.min(dims + 1, end), end).replace('/', '.');
    } else {
      base =
          switch (raw.charAt(dims)) {
            case 'B' -> "byte";
            case 'C' -> "char";
            case 'D' -> "double";
            case 'F' -> "float";
            case 'I' -> "int";
            case 'J' -> "long";
            case 'S' -> "short";
            case 'Z' -> "boolean";
            default -> raw.substring(dims);
          };
    }
    return base + "[]".repeat(dims);
  }

  private HeapDump run() {
    readHeader();
    int bodyStart = pos;
    walk();
    resolveNames();
    second = true;
    pos = bodyStart;
    walk();
    return build();
  }

  private void readHeader() {
    boolean ok = limit >= MAGIC.length;
    for (int i = 0; ok && i < MAGIC.length; i++) {
      ok = buf.get(i) == MAGIC[i];
    }
    if (!ok) {
      throw new HprofFormatException("not an HPROF file", -1, 0);
    }
    pos = MAGIC.length;
    long size = u4();
    if (size != 4 && size != 8) {
      throw new HprofFormatException("unsupported identifier size", -1, pos - 4);
    }
    idSize = (int) size;
    skip(8);
  }

  private void need(long n) {
    if (n < 0 || n > segEnd - (long) pos) {
      throw endOfFile();
    }
  }

  private HprofFormatException endOfFile() {
    return new HprofFormatException("unexpected end of file at offset " + limit, -1, limit);
  }

  private int u1() {
    need(1);
    return buf.get(pos++) & 0xFF;
  }

  private int u2() {
    need(2);
    int v = buf.getShort(pos) & 0xFFFF;
    pos += 2;
    return v;
  }

  private long u4() {
    need(4);
    long v = buf.getInt(pos) & 0xFFFFFFFFL;
    pos += 4;
    return v;
  }

  private long id() {
    need(idSize);
    long v = HeapDump.readId(buf, pos, idSize);
    pos += idSize;
    return v;
  }

  private void skip(long n) {
    need(n);
    pos += (int) n;
  }

  private void walk() {
    boolean openSegments = false;
    while (pos < limit) {
      int tag = u1();
      skip(4);
      long len = u4();
      need(len);
      int end = pos + (int) len;
      if (tag == 0x01 && !second) {
        string(end);
      } else if (tag == 0x02 && !second) {
        loadClass();
      } else if (tag == 0x0C || tag == 0x1C) {
        heap(end);
      }
      // A segmented dump ends with HEAP_DUMP_END (0x2C); without it, later segments are missing.
      openSegments = tag == 0x1C || (openSegments && tag != 0x2C);
      pos = end;
    }
    if (openSegments) {
      throw endOfFile();
    }
  }

  private void string(int end) {
    if (end - pos < idSize) {
      throw new HprofFormatException("string record is too short", 0x01, pos);
    }
    long sid = id();
    strings.put(sid, ((long) pos << 32) | (end - pos));
  }

  private void loadClass() {
    skip(4);
    long cid = id();
    skip(4);
    long nameId = id();
    classInfo(cid).nameId = nameId;
  }

  private ClassInfo classInfo(long cid) {
    ClassInfo c = classById.get(cid);
    if (c == null) {
      c = new ClassInfo(classes.size());
      classes.add(c);
      classById.put(cid, c);
    }
    return c;
  }

  private int primClass(int type) {
    if (primClass[type] < 0) {
      ClassInfo c = new ClassInfo(classes.size());
      c.name = PRIM_NAMES[type] + "[]";
      classes.add(c);
      primClass[type] = c.index;
    }
    return primClass[type];
  }

  private int rootSize(int tag) {
    return switch (tag) {
      case 0xFF, 0x05, 0x07 -> idSize;
      case 0x01 -> 2 * idSize;
      case 0x02, 0x03, 0x08 -> idSize + 8;
      case 0x04, 0x06 -> idSize + 4;
      default -> -1;
    };
  }

  private void heap(int end) {
    segEnd = end;
    try {
      heapBody(end);
    } finally {
      segEnd = limit;
    }
  }

  private void heapBody(int end) {
    while (pos < end) {
      int at = pos;
      int tag = u1();
      switch (tag) {
        case 0x20 -> classDump(at);
        case 0x21 -> instance(at);
        case 0x22 -> objArray(at);
        case 0x23 -> primArray(at);
        default -> {
          int size = rootSize(tag);
          if (size < 0) {
            throw new HprofFormatException(
                String.format(Locale.ROOT, "unknown heap record tag 0x%02x at offset %d", tag, at),
                tag,
                at);
          }
          long first = id();
          skip(size - idSize);
          if (second) {
            rootIds.add(first);
          }
        }
      }
    }
    if (pos > end) {
      throw new HprofFormatException("heap record overruns its segment", -1, pos);
    }
  }

  private HprofFormatException badType(int type) {
    return new HprofFormatException("unknown basic type " + type + " at offset " + pos, -1, pos);
  }

  private void skipValue(int type) {
    int size = typeSize(type, idSize);
    if (size < 0) {
      throw badType(type);
    }
    skip(size);
  }

  private void classDump(int at) {
    long cid = id();
    skip(4);
    long sup = id();
    skip(5L * idSize);
    skip(4);
    int pool = u2();
    for (int i = 0; i < pool; i++) {
      skip(2);
      skipValue(u1());
    }
    int sc = u2();
    long[] sNames = new long[sc];
    long[] sVals = new long[sc];
    for (int i = 0; i < sc; i++) {
      sNames[i] = id();
      int t = u1();
      if (t == 2) {
        sVals[i] = id();
      } else {
        skipValue(t);
      }
    }
    int fc = u2();
    long[] fNames = new long[fc];
    byte[] fTypes = new byte[fc];
    for (int i = 0; i < fc; i++) {
      fNames[i] = id();
      int t = u1();
      if (typeSize(t, idSize) < 0) {
        throw badType(t);
      }
      fTypes[i] = (byte) t;
    }
    if (!second) {
      ClassInfo c = classInfo(cid);
      c.superId = sup;
      c.staticNameIds = sNames;
      c.staticValues = sVals;
      c.fieldNameIds = fNames;
      c.fieldTypes = fTypes;
    } else {
      int node = addObject(cid, -1, 0, at);
      for (long v : sVals) {
        if (v != 0) {
          addEdge(node, v);
        }
      }
      rootIds.add(cid);
    }
  }

  private void instance(int at) {
    long oid = id();
    skip(4);
    long cid = id();
    long n = u4();
    need(n);
    int data = pos;
    pos += (int) n;
    if (second) {
      ClassInfo c = classInfo(cid);
      int node = addObject(oid, c.index, roundUp(16 + n), at);
      ClassInfo k = c;
      int p = data;
      int depth = 0;
      while (k != null && depth++ < MAX_SUPER_DEPTH) {
        for (int i = 0; i < k.fieldTypes.length; i++) {
          int size = typeSize(k.fieldTypes[i], idSize);
          if (p + size > pos) {
            return;
          }
          if (k.fieldTypes[i] == 2 && (k.referentField < 0 || i != k.referentField)) {
            long v = HeapDump.readId(buf, p, idSize);
            if (v != 0) {
              addEdge(node, v);
            }
          }
          p += size;
        }
        k = classById.get(k.superId);
      }
    }
  }

  private void objArray(int at) {
    long aid = id();
    skip(4);
    long len = u4();
    long acid = id();
    long bytes = len * idSize;
    need(bytes);
    int data = pos;
    pos += (int) bytes;
    if (second) {
      int node = addObject(aid, classInfo(acid).index, roundUp(16 + bytes), at);
      for (int p = data; p < pos; p += idSize) {
        long v = HeapDump.readId(buf, p, idSize);
        if (v != 0) {
          addEdge(node, v);
        }
      }
    }
  }

  private void primArray(int at) {
    long aid = id();
    skip(4);
    long len = u4();
    int type = u1();
    int size = typeSize(type, idSize);
    if (size < 0 || type == 2) {
      throw badType(type);
    }
    long bytes = len * size;
    skip(bytes);
    if (second) {
      addObject(aid, primClass(type), roundUp(16 + bytes), at);
    }
  }

  private static int roundUp(long bytes) {
    return (int) Math.min(Integer.MAX_VALUE - 7L, (bytes + 7) & ~7L);
  }

  private int addObject(long id, int classIndex, int size, int at) {
    int i = ids.n;
    index.put(id, i);
    ids.add(id);
    cls.add(classIndex);
    shallow.add(size);
    offsets.add(at);
    return i;
  }

  private void addEdge(int src, long targetId) {
    edgeSrc.add(src);
    edgeTgt.add(targetId);
  }

  private String text(long sid) {
    Long loc = strings.get(sid);
    if (loc == null) {
      return "<unknown>";
    }
    int off = (int) (loc >>> 32);
    int len = Math.min((int) (loc & 0xFFFFFFFFL), MAX_NAME_BYTES);
    byte[] b = new byte[len];
    buf.get(off, b);
    return new String(b, StandardCharsets.UTF_8);
  }

  private String[] names(long[] nameIds) {
    String[] out = new String[nameIds.length];
    for (int i = 0; i < out.length; i++) {
      out[i] = text(nameIds[i]);
    }
    return out;
  }

  private void resolveNames() {
    for (ClassInfo c : classes) {
      if (c.nameId != 0) {
        c.name = pretty(text(c.nameId));
      }
      c.staticNames = names(c.staticNameIds);
      c.fieldNames = names(c.fieldNameIds);
      if (c.name.equals("java.lang.ref.Reference")) {
        for (int i = 0; i < c.fieldNames.length; i++) {
          if (c.fieldNames[i].equals("referent")) {
            c.referentField = i;
          }
        }
      }
    }
    strings.clear();
  }

  private HeapDump build() {
    int n = ids.n;
    int[] start = new int[n + 1];
    int[] tg = new int[edgeSrc.n];
    int w = 0;
    int cur = 0;
    for (int i = 0; i < edgeSrc.n; i++) {
      int s = edgeSrc.a[i];
      int t = index.get(edgeTgt.a[i]);
      while (cur <= s) {
        start[cur++] = w;
      }
      if (t >= 0) {
        tg[w++] = t;
      }
    }
    while (cur <= n) {
      start[cur++] = w;
    }
    IntList rootIdx = new IntList();
    for (int i = 0; i < rootIds.n; i++) {
      int r = index.get(rootIds.a[i]);
      if (r >= 0) {
        rootIdx.add(r);
      }
    }
    return new HeapDump(
        buf,
        idSize,
        ids.toArray(),
        cls.toArray(),
        shallow.toArray(),
        offsets.toArray(),
        start,
        Arrays.copyOf(tg, w),
        rootIdx.toArray(),
        classes,
        classById);
  }
}
