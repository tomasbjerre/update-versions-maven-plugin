package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IgnoreFilterTest {

  @Test
  void emptyRegexpIgnoresNothing() {
    assertThat(IgnoreFilter.isIgnored("com.example", "widget", "1.0.0", "")).isFalse();
  }

  @Test
  void matchingCoordinateIsIgnored() {
    assertThat(
            IgnoreFilter.isIgnored(
                "com.example.fixture", "widget", "1.0.0", "com\\.example\\.fixture:widget:.*"))
        .isTrue();
  }

  @Test
  void nonMatchingCoordinateIsNotIgnored() {
    assertThat(
            IgnoreFilter.isIgnored(
                "com.example.fixture", "other", "1.0.0", "com\\.example\\.fixture:widget:.*"))
        .isFalse();
  }
}
