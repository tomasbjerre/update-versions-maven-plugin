package se.bjurr.updateversions.plugin.internal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import se.bjurr.updateversions.plugin.model.ArtifactKind;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

/**
 * Finds the dependencies and build plugins of one {@link MavenProject} that have newer versions
 * available. Shared by the {@code show-updates} goal and the end-of-build extension.
 */
public class UpdateFinder {
  private static final String DEFAULT_PLUGIN_GROUP_ID = "org.apache.maven.plugins";

  private final RepositorySystem repositorySystem;
  private final RepositorySystemSession session;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "RepositorySystem/RepositorySystemSession are Maven-managed components, not copyable value objects")
  public UpdateFinder(
      final RepositorySystem repositorySystem, final RepositorySystemSession session) {
    this.repositorySystem = repositorySystem;
    this.session = session;
  }

  /**
   * @param localPoms {@code groupId:artifactId:version} of the poms that count as "local", that is
   *     whose versions are updated with {@code versions:use-latest-releases} rather than {@code
   *     versions:update-parent}. For a single module that is the module itself; for a reactor build
   *     it is every module in the build.
   */
  public List<UpdateCandidate> find(
      final MavenProject project,
      final Set<String> localPoms,
      final boolean allowSnapshots,
      final String ignoreDependenciesRegexp) {
    final BomReader bomReader =
        new BomReader(this.repositorySystem, this.session, project.getRemoteProjectRepositories());
    final OriginResolver originResolver = new OriginResolver(project, bomReader);
    final AvailableVersionFinder versionFinder =
        new AvailableVersionFinder(
            this.repositorySystem,
            this.session,
            project.getRemoteProjectRepositories(),
            allowSnapshots);

    final List<UpdateCandidate> candidates = new ArrayList<>();
    this.findDependencyUpdates(
        project, localPoms, ignoreDependenciesRegexp, originResolver, versionFinder, candidates);
    this.findPluginUpdates(
        project, localPoms, ignoreDependenciesRegexp, originResolver, versionFinder, candidates);
    return candidates;
  }

  private void findDependencyUpdates(
      final MavenProject project,
      final Set<String> localPoms,
      final String ignoreDependenciesRegexp,
      final OriginResolver originResolver,
      final AvailableVersionFinder versionFinder,
      final List<UpdateCandidate> candidates) {
    for (final Dependency dependency : project.getDependencies()) {
      final OriginResolver.Resolution resolution =
          originResolver.resolve(dependency.getGroupId(), dependency.getArtifactId());
      if (resolution == null) {
        continue;
      }
      final String currentVersion = dependency.getVersion();
      if (IgnoreFilter.isIgnored(
          dependency.getGroupId(),
          dependency.getArtifactId(),
          currentVersion,
          ignoreDependenciesRegexp)) {
        continue;
      }
      final String newestVersion =
          versionFinder.findNewest(
              dependency.getGroupId(),
              dependency.getArtifactId(),
              dependency.getType(),
              currentVersion);
      if (newestVersion == null) {
        continue;
      }
      candidates.add(
          new UpdateCandidate(
              dependency.getGroupId(),
              dependency.getArtifactId(),
              currentVersion,
              newestVersion,
              resolution.getOrigin(),
              localPoms.contains(resolution.getRunLocation()),
              ArtifactKind.DEPENDENCY,
              resolution.isVersionProperty()));
    }
  }

  private void findPluginUpdates(
      final MavenProject project,
      final Set<String> localPoms,
      final String ignoreDependenciesRegexp,
      final OriginResolver originResolver,
      final AvailableVersionFinder versionFinder,
      final List<UpdateCandidate> candidates) {
    for (final Plugin plugin : project.getBuildPlugins()) {
      final String groupId =
          plugin.getGroupId() == null ? DEFAULT_PLUGIN_GROUP_ID : plugin.getGroupId();
      final OriginResolver.Resolution resolution =
          originResolver.resolvePlugin(groupId, plugin.getArtifactId());
      if (resolution == null) {
        continue;
      }
      final String currentVersion = plugin.getVersion();
      if (IgnoreFilter.isIgnored(
          groupId, plugin.getArtifactId(), currentVersion, ignoreDependenciesRegexp)) {
        continue;
      }
      final String newestVersion =
          versionFinder.findNewest(groupId, plugin.getArtifactId(), "maven-plugin", currentVersion);
      if (newestVersion == null) {
        continue;
      }
      candidates.add(
          new UpdateCandidate(
              groupId,
              plugin.getArtifactId(),
              currentVersion,
              newestVersion,
              resolution.getOrigin(),
              localPoms.contains(resolution.getRunLocation()),
              ArtifactKind.PLUGIN,
              resolution.isVersionProperty()));
    }
  }

  /** The {@code groupId:artifactId:version} used to identify a pom. */
  public static String gav(final MavenProject project) {
    return project.getGroupId() + ":" + project.getArtifactId() + ":" + project.getVersion();
  }
}
