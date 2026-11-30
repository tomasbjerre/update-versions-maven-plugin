package se.bjurr.updateversions.plugin.internal;

import java.util.Map;

/** Ported from {@code update-versions-gradle-plugin}'s {@code runningInCI}. */
public final class CiDetector {

  private CiDetector() {}

  public static boolean isRunningInCi() {
    return isRunningInCi(System.getenv());
  }

  public static boolean isRunningInCi(final Map<String, String> env) {
    return toBoolean(env.get("CI"))
        || toBoolean(env.get("GITHUB_ACTIONS"))
        || toBoolean(env.get("GITLAB_CI"))
        || toBoolean(env.get("TRAVIS"))
        || toBoolean(env.get("CIRCLECI"))
        || env.get("JENKINS_URL") != null
        || toBoolean(env.get("TF_BUILD")) // Azure Pipelines
        || toBoolean(env.get("BUILDKITE"));
  }

  private static boolean toBoolean(final String value) {
    return value != null && Boolean.parseBoolean(value);
  }
}
