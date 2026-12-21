package se.bjurr.updateversions.plugin.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.version.Version;

/** Finds the newest available version of an artifact, above the one currently in use. */
public class AvailableVersionFinder {
  private final VersionLookup versionLookup;
  private final List<RemoteRepository> remoteRepositories;
  private final boolean allowSnapshots;

  public AvailableVersionFinder(
      final RepositorySystem repositorySystem,
      final RepositorySystemSession session,
      final List<RemoteRepository> remoteRepositories,
      final boolean allowSnapshots) {
    this.versionLookup = VersionLookup.forSession(repositorySystem, session);
    this.remoteRepositories = new ArrayList<>(remoteRepositories);
    this.allowSnapshots = allowSnapshots;
  }

  /**
   * Completes with the newest version above {@code currentVersion}, or with {@code null} if there
   * is none. The lookup runs in the background: call this for every artifact first, then wait.
   */
  public CompletableFuture<String> findNewest(
      final String groupId,
      final String artifactId,
      final String type,
      final String currentVersion) {
    if (currentVersion == null || currentVersion.trim().isEmpty()) {
      return CompletableFuture.completedFuture(null);
    }
    return this.versionLookup
        .versionsAbove(groupId, artifactId, type, currentVersion, this.remoteRepositories)
        .thenApply(versions -> newest(versions, this.allowSnapshots));
  }

  /** The newest of {@code candidates} that is stable, and not a snapshot unless allowed. */
  static String newest(final List<? extends Version> candidates, final boolean allowSnapshots) {
    Version newest = null;
    for (final Version candidate : candidates) {
      if (!allowSnapshots && candidate.toString().toUpperCase().endsWith("SNAPSHOT")) {
        continue;
      }
      if (!VersionStability.isStable(candidate.toString())) {
        continue;
      }
      if (newest == null || candidate.compareTo(newest) > 0) {
        newest = candidate;
      }
    }
    return newest == null ? null : newest.toString();
  }
}
