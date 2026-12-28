package se.bjurr.updateversions.plugin.internal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExcludesFilterTest {
  private static boolean excluded(final String excludes) {
    return ExcludesFilter.isExcluded("org.example", "lib", "jar", null, "1.0", excludes);
  }

  @Test
  void matchesPatterns() {
    assertTrue(excluded("org.example:lib"));
    assertTrue(excluded("other:x, org.*"));
    assertTrue(excluded("org.example:lib:*:*:1.*"));
    assertFalse(excluded("org.example:li"));
    assertFalse(excluded("orgXexample:lib"));
    assertFalse(excluded(""));
  }
}
