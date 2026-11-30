package se.bjurr.updateversions.plugin.internal;

import java.util.Locale;
import java.util.stream.Stream;

/**
 * Ported from {@code update-versions-gradle-plugin}'s {@code isNonStable}: a version is stable if
 * it contains one of the usual release keywords, or looks like a plain numeric version.
 */
public final class VersionStability {

  private VersionStability() {}

  public static boolean isStable(final String version) {
    final boolean stableKeyword =
        Stream.of("RELEASE", "FINAL", "GA")
            .anyMatch(keyword -> version.toUpperCase(Locale.ROOT).contains(keyword));
    final boolean stableVersionPattern = version.matches("^[0-9,.v-]+(-r)?$");
    return stableKeyword || stableVersionPattern;
  }
}
