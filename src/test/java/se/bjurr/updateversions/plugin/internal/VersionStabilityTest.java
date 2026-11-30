package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VersionStabilityTest {

  @Test
  void plainNumericVersionsAreStable() {
    assertThat(VersionStability.isStable("1.2.3")).isTrue();
    assertThat(VersionStability.isStable("33.8.0")).isTrue();
    assertThat(VersionStability.isStable("1.2.3-r")).isTrue();
    assertThat(VersionStability.isStable("1.2.3.v20240101")).isTrue();
  }

  @Test
  void versionsWithAReleaseKeywordAreStable() {
    assertThat(VersionStability.isStable("3.8.0.RELEASE")).isTrue();
    assertThat(VersionStability.isStable("1.0-FINAL")).isTrue();
    assertThat(VersionStability.isStable("1.0-GA")).isTrue();
  }

  @Test
  void preReleaseQualifiersAreNotStable() {
    assertThat(VersionStability.isStable("2.0.0-alpha")).isFalse();
    assertThat(VersionStability.isStable("2.0.0-beta1")).isFalse();
    assertThat(VersionStability.isStable("2.0.0-RC1")).isFalse();
    assertThat(VersionStability.isStable("2.0.0-M1")).isFalse();
  }
}
