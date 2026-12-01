package se.bjurr.updateversions.plugin.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.eclipse.aether.RepositorySystemSession;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

/**
 * Logic shared between the end-of-build extension and the {@code show-updates} goal, kept free of
 * Maven's session classes where possible so it can be unit tested.
 */
public final class EndOfBuild {
  /**
   * Set in the repository session's data by the extension when it is going to print the report at
   * the end of the build, so that a {@code show-updates} execution bound to a phase stays quiet
   * instead of printing the same report twice.
   */
  public static final String DEFERRED_KEY = "se.bjurr.updateversions.reportAtEndOfBuild";

  /**
   * Set in the repository session's data by the extension when it would have printed the report
   * but is running in CI, so that it prints a line saying so at the end of the build and a {@code
   * show-updates} execution bound to a phase does not print that line a second time.
   */
  public static final String SKIPPED_IN_CI_KEY = "se.bjurr.updateversions.skippedInCi";

  public static final String SKIPPED_IN_CI_MESSAGE =
      "update-versions: running in CI, saving time by not showing updatable dependencies";

  private static final Set<String> CLEAN_PHASES = Set.of("pre-clean", "clean", "post-clean");

  private EndOfBuild() {}

  /** Whether the extension will print the report at the end of this build. */
  public static boolean isDeferred(final RepositorySystemSession session) {
    return session != null && Boolean.TRUE.equals(session.getData().get(DEFERRED_KEY));
  }

  /** Whether the extension skipped the report because it is running in CI. */
  public static boolean isSkippedInCi(final RepositorySystemSession session) {
    return session != null && Boolean.TRUE.equals(session.getData().get(SKIPPED_IN_CI_KEY));
  }

  /**
   * Whether the requested goals run a build lifecycle other than {@code clean}. Plain plugin goals,
   * such as {@code dependency:tree} or {@code update-versions:show-updates}, don't count: they are
   * not builds, and in the latter case the goal prints the report itself.
   */
  public static boolean runsBuildLifecycle(final Collection<String> goals) {
    for (final String goal : goals) {
      final String trimmed = goal == null ? "" : goal.trim().toLowerCase(Locale.ROOT);
      if (!trimmed.isEmpty() && !trimmed.contains(":") && !CLEAN_PHASES.contains(trimmed)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Drops duplicates, as reported when several modules share a dependency, keeping the order. A
   * dependency inherited from a parent that is itself in the build is reported by that parent as
   * {@code DIRECT} and by every child as {@code PARENT}: only the former is kept.
   */
  public static List<UpdateCandidate> merge(final Collection<UpdateCandidate> candidates) {
    final Set<String> declaredDirectly = new HashSet<>();
    for (final UpdateCandidate candidate : candidates) {
      if (candidate.getOrigin() == DependencyOrigin.DIRECT) {
        declaredDirectly.add(versionKey(candidate));
      }
    }
    final Set<String> seen = new HashSet<>();
    final List<UpdateCandidate> merged = new ArrayList<>();
    for (final UpdateCandidate candidate : candidates) {
      if (candidate.getOrigin() == DependencyOrigin.PARENT
          && declaredDirectly.contains(versionKey(candidate))) {
        continue;
      }
      if (seen.add(versionKey(candidate) + ":" + candidate.getOrigin())) {
        merged.add(candidate);
      }
    }
    return merged;
  }

  private static String versionKey(final UpdateCandidate candidate) {
    return candidate.getKind()
        + ":"
        + candidate.getGa()
        + ":"
        + candidate.getCurrentVersion()
        + ":"
        + candidate.getNewestVersion()
        + ":"
        + candidate.isLocal();
  }
}
