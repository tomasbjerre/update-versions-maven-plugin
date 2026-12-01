package se.bjurr.updateversions.plugin.internal;

import java.io.File;

/**
 * Detects whether the build was set up with the Maven Wrapper, so suggested commands can use {@code
 * ./mvnw} instead of a bare {@code mvn} that might not be the version the project expects.
 */
public final class WrapperDetector {
  private WrapperDetector() {}

  /**
   * @param executionRootDirectory the directory Maven was invoked from, where a wrapper script
   *     would live if one is used. May be {@code null}.
   * @return {@code "./mvnw"} if a {@code mvnw} script is present there, otherwise {@code "mvn"}.
   */
  public static String mvnCommand(final String executionRootDirectory) {
    if (executionRootDirectory != null && new File(executionRootDirectory, "mvnw").isFile()) {
      return "./mvnw";
    }
    return "mvn";
  }
}
