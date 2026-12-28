package io.github.trysac.heap_dump_summarizer;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Writes small HPROF files by hand for the tests. */
final class HprofBuilder {
  static final String SECRET = "hunter2" + "x".repeat(100);

  final int idSize;
  private final ByteArrayOutputStream out = new ByteArrayOutputStream();

  /** A growing record body. */
  final class Body {
    private final ByteArrayOutputStream o = new ByteArrayOutputStream();

    Body u1(int v) {
      o.write(v);
      return this;
    }

    Body u2(int v) {
      o.write(v >> 8);
      o.write(v);
      return this;
    }

    Body u4(long v) {
      o.write((int) (v >>> 24));
      o.write((int) (v >>> 16));
      o.write((int) (v >>> 8));
      o.write((int) v);
      return this;
    }

    Body id(long v) {
      if (idSize == 4) {
        return u4(v);
      }
      u4(v >>> 32);
      return u4(v);
    }

    Body raw(byte[] data) {
      o.writeBytes(data);
      return this;
    }

    byte[] toBytes() {
      return o.toByteArray();
    }

    int size() {
      return o.size();
    }
  }

  HprofBuilder(int idSize) {
    this.idSize = idSize;
    out.writeBytes("JAVA PROFILE 1.0.2".getBytes(StandardCharsets.US_ASCII));
    out.write(0);
    out.writeBytes(new Body().u4(idSize).u4(0).u4(0).toBytes());
  }

  Body body() {
    return new Body();
  }

  void rec(int tag, Body b) {
    out.writeBytes(new Body().u1(tag).u4(0).u4(b.size()).toBytes());
    out.writeBytes(b.toBytes());
  }

  void string(long id, String text) {
    rec(1, body().id(id).raw(text.getBytes(StandardCharsets.UTF_8)));
  }

  void loadClass(int serial, long classId, long nameId) {
    rec(2, body().u4(serial).id(classId).u4(0).id(nameId));
  }

  void classDump(
      Body h, long cid, long sup, long staticName, long staticValue, long[] names, int[] types) {
    h.u1(0x20).id(cid).u4(0).id(sup).id(0).id(0).id(0).id(0).id(0).u4(0).u2(0);
    if (staticName == 0) {
      h.u2(0);
    } else {
      h.u2(1).id(staticName).u1(2).id(staticValue);
    }
    h.u2(names.length);
    for (int i = 0; i < names.length; i++) {
      h.id(names[i]).u1(types[i]);
    }
  }

  void instance(Body h, long oid, long cid, byte[] data) {
    h.u1(0x21).id(oid).u4(0).id(cid).u4(data.length).raw(data);
  }

  void objArray(Body h, long aid, long cid, long... elems) {
    h.u1(0x22).id(aid).u4(0).u4(elems.length).id(cid);
    for (long e : elems) {
      h.id(e);
    }
  }

  void primArray(Body h, long aid, int type, byte[] data, int len) {
    h.u1(0x23).id(aid).u4(0).u4(len).u1(type).raw(data);
  }

  byte[] build() {
    return out.toByteArray();
  }

  static byte[] standard(int idSize) {
    HprofBuilder b = new HprofBuilder(idSize);
    b.string(1, "Node");
    b.string(2, "next");
    b.string(3, "payload");
    b.string(4, "Holder");
    b.string(5, "ROOT");
    b.string(6, "[LNode;");
    b.loadClass(1, 100, 1);
    b.loadClass(2, 101, 4);
    b.loadClass(3, 102, 6);
    Body h = b.body();
    b.classDump(h, 100, 0, 0, 0, new long[] {2, 3}, new int[] {2, 10});
    b.classDump(h, 101, 0, 5, 1000, new long[0], new int[0]);
    b.instance(h, 1000, 100, b.body().id(1001).u4(7).toBytes());
    b.instance(h, 1001, 100, b.body().id(0).u4(8).toBytes());
    b.objArray(h, 2000, 102, 1000, 1001);
    b.primArray(h, 3000, 10, new byte[40], 10);
    b.rec(0x0C, h);
    return b.build();
  }

  static byte[] weak() {
    HprofBuilder b = new HprofBuilder(4);
    b.string(1, "java/lang/ref/Reference");
    b.string(2, "referent");
    b.string(3, "java/lang/ref/WeakReference");
    b.string(4, "Holder");
    b.string(5, "REF");
    b.string(6, "Plain");
    b.loadClass(1, 300, 1);
    b.loadClass(2, 301, 3);
    b.loadClass(3, 302, 6);
    b.loadClass(4, 101, 4);
    Body h = b.body();
    b.classDump(h, 300, 0, 0, 0, new long[] {2}, new int[] {2});
    b.classDump(h, 301, 300, 0, 0, new long[0], new int[0]);
    b.classDump(h, 302, 0, 0, 0, new long[0], new int[0]);
    b.classDump(h, 101, 0, 5, 400, new long[0], new int[0]);
    b.instance(h, 400, 301, b.body().id(401).toBytes());
    b.instance(h, 401, 302, new byte[0]);
    b.rec(0x0C, h);
    return b.build();
  }

  static byte[] strings() {
    HprofBuilder b = new HprofBuilder(8);
    b.string(1, "java/lang/String");
    b.string(2, "value");
    b.string(3, "coder");
    b.loadClass(1, 200, 1);
    Body h = b.body();
    b.classDump(h, 200, 0, 0, 0, new long[] {2, 3}, new int[] {2, 8});
    b.instance(h, 5000, 200, b.body().id(5001).u1(0).toBytes());
    byte[] secret = SECRET.getBytes(StandardCharsets.ISO_8859_1);
    b.primArray(h, 5001, 8, secret, secret.length);
    b.instance(h, 5002, 200, b.body().id(5003).u1(0).toBytes());
    b.primArray(h, 5003, 5, b.body().u2('h').u2('i').toBytes(), 2);
    b.instance(h, 5004, 200, b.body().id(5005).u1(1).toBytes());
    b.primArray(h, 5005, 8, new byte[] {'o', 0, 'k', 0}, 4);
    b.rec(0x0C, h);
    return b.build();
  }

  static byte[] leak() {
    HprofBuilder b = new HprofBuilder(4);
    b.string(1, "java/util/ArrayList");
    b.string(2, "elementData");
    b.string(3, "LeakFixture");
    b.string(4, "CACHE");
    b.string(5, "pkg/Entry");
    b.string(6, "data");
    b.string(7, "[Ljava/lang/Object;");
    b.loadClass(1, 100, 1);
    b.loadClass(2, 101, 3);
    b.loadClass(3, 102, 5);
    b.loadClass(4, 103, 7);
    Body h = b.body();
    b.classDump(h, 100, 0, 0, 0, new long[] {2}, new int[] {2});
    b.classDump(h, 101, 0, 4, 1000, new long[0], new int[0]);
    b.classDump(h, 102, 0, 0, 0, new long[] {6}, new int[] {2});
    b.instance(h, 1000, 100, b.body().id(2000).toBytes());
    long[] elems = new long[10_000];
    for (int i = 0; i < elems.length; i++) {
      elems[i] = 10_000L + i;
    }
    b.objArray(h, 2000, 103, elems);
    for (int i = 0; i < 10_000; i++) {
      b.instance(h, 10_000L + i, 102, b.body().id(100_000L + i).toBytes());
      b.primArray(h, 100_000L + i, 8, new byte[64], 64);
    }
    b.rec(0x0C, h);
    return b.build();
  }
}
