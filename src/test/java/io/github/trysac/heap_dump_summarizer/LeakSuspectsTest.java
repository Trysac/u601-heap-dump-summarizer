package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests of {@link LeakSuspects}. */
class LeakSuspectsTest {

  @Test
  void aStaticListWith10000EntriesIsTheFirstSuspect() {
    HeapDump dump = HprofParser.parse(HprofBuilder.leak());
    List<LeakSuspects.Suspect> suspects = LeakSuspects.find(dump, 3);
    LeakSuspects.Suspect first = suspects.get(0);
    assertEquals("java.util.ArrayList", first.className());
    assertEquals("static LeakFixture.CACHE", first.path().get(0));
    assertTrue(first.percent() > 99.0 && first.percent() <= 100.0);
    assertEquals(dump.indexOfId(1000), first.node());
    assertTrue(first.retainedBytes() > 10_000L * 64);
  }

  @Test
  void rejectsABadLimit() {
    HeapDump dump = HprofParser.parse(HprofBuilder.standard(4));
    assertThrows(IllegalArgumentException.class, () -> LeakSuspects.find(dump, 0));
  }

  @Test
  void anObjectReachedOnlyFromARootRecordGetsAPlainPath() {
    HprofBuilder b = new HprofBuilder(4);
    HprofBuilder.Body h = b.body();
    b.primArray(h, 1, 8, new byte[1000], 1000);
    h.u1(0xFF).id(1);
    b.rec(0x0C, h);
    HeapDump dump = HprofParser.parse(b.build());
    List<LeakSuspects.Suspect> suspects = LeakSuspects.find(dump, 1);
    assertEquals(List.of("byte[]"), suspects.get(0).path());
  }
}
