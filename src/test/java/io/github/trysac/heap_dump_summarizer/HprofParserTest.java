package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests of {@link HprofParser} with hand-written binary fixtures. */
@Timeout(60)
class HprofParserTest {

  @ParameterizedTest
  @ValueSource(ints = {4, 8})
  void readsBothIdentifierSizes(int idSize) {
    HeapDump dump = HprofParser.parse(HprofBuilder.standard(idSize));
    assertEquals(idSize, dump.idSize());
    assertEquals(6, dump.objectCount());
    Map<String, HeapDump.ClassStat> stats =
        dump.classStats().stream().collect(Collectors.toMap(HeapDump.ClassStat::name, s -> s));
    int nodeBytes = (16 + idSize + 4 + 7) / 8 * 8;
    int arrayBytes = (16 + 2 * idSize + 7) / 8 * 8;
    assertEquals(2, stats.get("Node").instances());
    assertEquals(2L * nodeBytes, stats.get("Node").shallowBytes());
    assertEquals(56, stats.get("int[]").shallowBytes());
    assertEquals(arrayBytes, stats.get("Node[]").shallowBytes());
    assertEquals(2, dump.instanceCount("Node"));
    Dominators dom = dump.dominators();
    int holder = dump.indexOfId(101);
    int first = dump.indexOfId(1000);
    int second = dump.indexOfId(1001);
    assertEquals(holder, dom.idom(first));
    assertEquals(first, dom.idom(second));
    assertEquals(2L * nodeBytes, dom.retained(first));
    assertFalse(dom.reachable(dump.indexOfId(2000)));
    assertTrue(dump.isClassObject(holder));
    assertEquals("class Holder", dump.className(holder));
    assertEquals(56, dump.shallowSize(dump.indexOfId(3000)));
    assertEquals(-1, dump.indexOfId(99_999));
    assertTrue(dump.totalShallowBytes() > 0);
  }

  @Test
  void anUnknownTagInsideTheHeapSegmentIsReported() {
    HprofBuilder b = new HprofBuilder(4);
    b.rec(0x0C, b.body().u1(0x7f));
    HprofFormatException e =
        assertThrows(HprofFormatException.class, () -> HprofParser.parse(b.build()));
    assertEquals(0x7f, e.tag());
    assertEquals(40, e.offset());
    assertTrue(e.getMessage().contains("0x7f"));
    assertEquals("HPROF_FORMAT", e.code());
  }

  @Test
  void aTruncatedFileGivesAnErrorAtTheEnd() {
    byte[] cut = Arrays.copyOf(HprofBuilder.standard(8), 128);
    HprofFormatException e = assertThrows(HprofFormatException.class, () -> HprofParser.parse(cut));
    assertEquals("unexpected end of file at offset 128", e.getMessage());
    assertEquals(128, e.offset());
  }

  @Test
  void aSegmentedDumpCutBeforeItsEndRecordIsTruncated() {
    HprofBuilder b = new HprofBuilder(8);
    for (int i = 1; i <= 2; i++) {
      HprofBuilder.Body h = b.body();
      b.primArray(h, i, 10, new byte[4], 1);
      b.rec(0x1C, h);
    }
    byte[] cut = b.build();
    HprofFormatException e = assertThrows(HprofFormatException.class, () -> HprofParser.parse(cut));
    assertEquals("unexpected end of file at offset " + cut.length, e.getMessage());
    assertEquals(cut.length, e.offset());
    b.rec(0x2C, b.body());
    assertEquals(2, HprofParser.parse(b.build()).objectCount());
  }

  @Test
  void aStringWhoseValueIsNotAPrimitiveArrayIsSkipped() {
    long stringClass = 0x0500_0001L;
    HprofBuilder b = new HprofBuilder(8);
    b.string(1, "java/lang/String");
    b.string(2, "value");
    b.loadClass(1, stringClass, 1);
    HprofBuilder.Body h = b.body();
    b.classDump(h, stringClass, 0, 0, 0, new long[] {2}, new int[] {2});
    b.instance(h, 5000, stringClass, b.body().id(5000).toBytes());
    b.rec(0x0C, h);
    assertTrue(HprofParser.parse(b.build()).strings(10, 80).isEmpty());
  }

  @Test
  void rejectsFilesThatAreNotDumps() {
    byte[] text = "hello".getBytes(StandardCharsets.US_ASCII);
    assertThrows(HprofFormatException.class, () -> HprofParser.parse(text));
    assertThrows(HprofFormatException.class, () -> HprofParser.parse(new byte[0]));
    HprofBuilder bad = new HprofBuilder(3);
    HprofFormatException e =
        assertThrows(HprofFormatException.class, () -> HprofParser.parse(bad.build()));
    assertTrue(e.getMessage().contains("identifier size"));
  }

  @Test
  void skipsUnknownTopLevelRecords() {
    HprofBuilder b = new HprofBuilder(4);
    b.rec(0x55, b.body().u4(1));
    assertEquals(0, HprofParser.parse(b.build()).objectCount());
  }

  @Test
  void readsEveryRootRecordKind() {
    HprofBuilder b = new HprofBuilder(4);
    HprofBuilder.Body h = b.body();
    b.classDump(h, 100, 0, 0, 0, new long[0], new int[0]);
    b.instance(h, 1000, 100, new byte[0]);
    int[][] kinds = {{0xFF, 0}, {1, 4}, {2, 8}, {3, 8}, {4, 4}, {5, 0}, {6, 4}, {7, 0}, {8, 8}};
    for (int[] k : kinds) {
      h.u1(k[0]).id(1000).raw(new byte[k[1]]);
    }
    b.rec(0x1C, h);
    b.rec(0x2C, b.body());
    HeapDump dump = HprofParser.parse(b.build());
    assertEquals(2, dump.objectCount());
    assertTrue(dump.dominators().reachable(dump.indexOfId(1000)));
  }

  @Test
  void rejectsUnknownBasicTypesAndHugeArrays() {
    HprofBuilder b = new HprofBuilder(4);
    HprofBuilder.Body h = b.body();
    b.primArray(h, 1, 12, new byte[0], 0);
    b.rec(0x0C, h);
    assertThrows(HprofFormatException.class, () -> HprofParser.parse(b.build()));
    HprofBuilder c = new HprofBuilder(4);
    HprofBuilder.Body g = c.body();
    g.u1(0x22).id(1).u4(0).u4(1_000_000).id(2);
    c.rec(0x0C, g);
    HprofFormatException e =
        assertThrows(HprofFormatException.class, () -> HprofParser.parse(c.build()));
    assertTrue(e.getMessage().startsWith("unexpected end of file at offset "));
  }

  @Test
  void weakSoftAndPhantomReferencesAreNotFollowed() {
    HeapDump dump = HprofParser.parse(HprofBuilder.weak());
    Dominators dom = dump.dominators();
    assertTrue(dom.reachable(dump.indexOfId(400)));
    assertFalse(dom.reachable(dump.indexOfId(401)));
  }

  @Test
  void parsesFromAFileAndReportsMissingFiles(@TempDir Path dir) throws IOException {
    Path file = dir.resolve("a.hprof");
    Files.write(file, HprofBuilder.standard(4));
    assertEquals(6, HprofParser.parse(file).objectCount());
    assertThrows(IOException.class, () -> HprofParser.parse(dir.resolve("missing.hprof")));
  }

  @Test
  void prettyPrintsArrayNames() {
    assertEquals("java.lang.String[][]", HprofParser.pretty("[[Ljava/lang/String;"));
    assertEquals("int[]", HprofParser.pretty("[I"));
    assertEquals("boolean[]", HprofParser.pretty("[Z"));
    assertEquals("?[]", HprofParser.pretty("["));
    assertEquals("a.B", HprofParser.pretty("a/B"));
  }

  @Test
  @org.junit.jupiter.api.DisplayName("int[10]")
  void intArrayOfTenHas56Bytes() {
    HeapDump dump = HprofParser.parse(HprofBuilder.standard(4));
    assertEquals(56, dump.shallowSize(dump.indexOfId(3000)));
  }

  @Test
  @org.junit.jupiter.api.DisplayName("java.lang.ref.Reference")
  void referenceReferentIsNotFollowed() {
    HeapDump dump = HprofParser.parse(HprofBuilder.weak());
    assertFalse(dump.dominators().reachable(dump.indexOfId(401)));
  }

  @Test
  @org.junit.jupiter.api.DisplayName("index memory stays under the limit")
  void indexMemoryStaysUnderTheLimit() {
    HeapDump dump = HprofParser.parse(HprofBuilder.leak());
    assertTrue(dump.bytesPerObject() < 64, "bytes per object: " + dump.bytesPerObject());
    assertTrue(dump.indexBytes() > 0);
  }
}
