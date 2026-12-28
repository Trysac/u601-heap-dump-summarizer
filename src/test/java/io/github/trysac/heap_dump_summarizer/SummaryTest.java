package io.github.trysac.heap_dump_summarizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Tests of {@link Summary} and of the string handling of {@link HeapDump}. */
class SummaryTest {

  @Test
  void stringContentsAreHiddenByDefault() {
    HeapDump dump = HprofParser.parse(HprofBuilder.strings());
    Summary summary = Summary.of(dump, 10, false);
    assertFalse(summary.toText().contains("hunter2"));
    assertFalse(summary.toJson().contains("hunter2"));
    assertFalse(summary.toJson().contains("strings"));
    assertTrue(summary.strings().isEmpty());
  }

  @Test
  void showStringsPrintsTheFirst80Characters() {
    HeapDump dump = HprofParser.parse(HprofBuilder.strings());
    Summary summary = Summary.of(dump, 10, true);
    String first80 = HprofBuilder.SECRET.substring(0, 80);
    String text = summary.toText();
    assertTrue(text.contains(first80));
    assertFalse(text.contains(HprofBuilder.SECRET.substring(0, 81)));
    assertTrue(summary.strings().contains("hi"));
    assertTrue(summary.strings().contains("ok"));
    assertTrue(summary.toJson().contains("\"strings\":["));
  }

  @Test
  void reportsClassesObjectsAndSuspects() {
    HeapDump dump = HprofParser.parse(HprofBuilder.leak());
    Summary summary = Summary.of(dump, 3, false);
    assertEquals(3, summary.topClasses().size());
    assertEquals(3, summary.topObjects().size());
    assertEquals("java.util.ArrayList", summary.suspects().get(0).className());
    String text = summary.toText();
    assertTrue(text.contains("Heap dump summary"));
    assertTrue(text.contains("static LeakFixture.CACHE -> java.util.ArrayList"));
    String json = summary.toJson();
    assertTrue(json.startsWith("{\"objects\":" + dump.objectCount()));
    assertTrue(json.contains("\"leakSuspects\":[{"));
    assertTrue(json.endsWith("}"));
  }

  @Test
  void rejectsABadTop() {
    HeapDump dump = HprofParser.parse(HprofBuilder.standard(4));
    assertThrows(IllegalArgumentException.class, () -> Summary.of(dump, 0, false));
  }

  @Test
  void quotesJsonStrings() {
    String quoted = Summary.quote("a\"b\\c\n\r\t" + (char) 1);
    assertEquals("\"a\\\"b\\\\c\\n\\r\\t\\u0001\"", quoted);
  }
}
