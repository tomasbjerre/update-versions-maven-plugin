package se.bjurr.updateversions.plugin.internal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.VersionRangeRequest;
import org.eclipse.aether.resolution.VersionRangeResolutionException;
import org.eclipse.aether.resolution.VersionRangeResult;
import org.eclipse.aether.version.Version;

/** Finds the newest available version of an artifact, above the one currently in use. */
public class AvailableVersionFinder {
  private final RepositorySystem repositorySystem;
  private final RepositorySystemSession session;
  private final List<RemoteRepository> remoteRepositories;
  private final boolean allowSnapshots;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "RepositorySystem/RepositorySystemSession are Maven-managed components, not copyable value objects")
  public AvailableVersionFinder(
      final RepositorySystem repositorySystem,
      final RepositorySystemSession session,
      final List<RemoteRepository> remoteRepositories,
      final boolean allowSnapshots) {
    this.repositorySystem = repositorySystem;
    this.session = session;
    this.remoteRepositories = new ArrayList<>(remoteRepositories);
    this.allowSnapshots = allowSnapshots;
  }

  /** Returns the newest version above {@code currentVersion}, or {@code null} if there is none. */
  public String findNewest(
      final String groupId,
      final String artifactId,
      final String type,
      final String currentVersion) {
    if (currentVersion == null || currentVersion.trim().isEmpty()) {
      return null;
    }
    try {
      final Artifact artifact =
          new DefaultArtifact(
              groupId, artifactId, type == null ? "jar" : type, "(" + currentVersion + ",)");
      final VersionRangeRequest request =
          new VersionRangeRequest(artifact, this.remoteRepositories, null);
      final VersionRangeResult result =
          this.repositorySystem.resolveVersionRange(this.session, request);
      Version newest = null;
      for (final Version candidate : result.getVersions()) {
        if (!this.allowSnapshots && candidate.toString().toUpperCase().endsWith("SNAPSHOT")) {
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
    } catch (final VersionRangeResolutionException e) {
      return null;
    }
  }
}
