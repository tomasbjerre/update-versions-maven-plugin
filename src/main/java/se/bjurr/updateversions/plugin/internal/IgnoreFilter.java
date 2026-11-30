package se.bjurr.updateversions.plugin.internal;

/**
 * Ported from {@code update-versions-gradle-plugin}'s {@code ignoreDependenciesRegexp}: a
 * dependency whose {@code groupId:artifactId:version} fully matches the regexp is ignored. An empty
 * regexp (the default) ignores nothing.
 */
public final class IgnoreFilter {

  private IgnoreFilter() {}

  public static boolean isIgnored(
      final String groupId,
      final String artifactId,
      final String version,
      final String ignoreDependenciesRegexp) {
    if (ignoreDependenciesRegexp == null || ignoreDependenciesRegexp.isEmpty()) {
      return false;
    }
    return (groupId + ":" + artifactId + ":" + version).matches(ignoreDependenciesRegexp);
  }
}
