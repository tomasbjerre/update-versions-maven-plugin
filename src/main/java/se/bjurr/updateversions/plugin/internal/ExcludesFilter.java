package se.bjurr.updateversions.plugin.internal;

import java.util.regex.Pattern;

/**
 * Supports the {@code excludes} property of {@code versions-maven-plugin}: comma separated {@code
 * groupId:artifactId:type:classifier:version} patterns, where {@code *} is a wildcard and omitted
 * trailing parts match anything.
 */
public final class ExcludesFilter {

  private ExcludesFilter() {}

  public static boolean isExcluded(
      final String groupId,
      final String artifactId,
      final String type,
      final String classifier,
      final String version,
      final String excludes) {
    if (excludes == null || excludes.trim().isEmpty()) {
      return false;
    }
    final String[] actual = {groupId, artifactId, type, classifier, version};
    for (final String pattern : excludes.split(",")) {
      if (!pattern.trim().isEmpty() && matches(pattern.trim().split(":", -1), actual)) {
        return true;
      }
    }
    return false;
  }

  private static boolean matches(final String[] pattern, final String[] actual) {
    if (pattern.length > actual.length) {
      return false;
    }
    for (int i = 0; i < pattern.length; i++) {
      final String regexp = Pattern.quote(pattern[i]).replace("*", "\\E.*\\Q");
      final String value = actual[i] == null ? "" : actual[i];
      if (!pattern[i].isEmpty() && !value.matches(regexp)) {
        return false;
      }
    }
    return true;
  }
}
