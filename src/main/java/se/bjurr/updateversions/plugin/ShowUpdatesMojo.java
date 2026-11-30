package se.bjurr.updateversions.plugin;

import java.util.ArrayList;
import java.util.List;
import org.apache.maven.model.Dependency;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.repository.RemoteRepository;
import se.bjurr.updateversions.plugin.internal.AvailableVersionFinder;
import se.bjurr.updateversions.plugin.internal.BomReader;
import se.bjurr.updateversions.plugin.internal.CiDetector;
import se.bjurr.updateversions.plugin.internal.IgnoreFilter;
import se.bjurr.updateversions.plugin.internal.OriginResolver;
import se.bjurr.updateversions.plugin.internal.ReportPrinter;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

/**
 * Prints the dependencies that have newer versions available, split into what's declared directly
 * in this module and what comes from a parent POM, a {@code dependencyManagement} entry, or an
 * imported BOM (tagged accordingly), with one {@code versions-maven-plugin} command for each of
 * those two groups.
 *
 * <p>Bind it to a lifecycle phase to have it print automatically, e.g.:
 *
 * <pre>{@code
 * <plugin>
 *   <groupId>se.bjurr.updateversions</groupId>
 *   <artifactId>update-versions-maven-plugin</artifactId>
 *   <version>...</version>
 *   <executions>
 *     <execution>
 *       <goals><goal>show-updates</goal></goals>
 *     </execution>
 *   </executions>
 * </plugin>
 * }</pre>
 */
@Mojo(
    name = "show-updates",
    defaultPhase = LifecyclePhase.VERIFY,
    requiresProject = true,
    threadSafe = true)
public class ShowUpdatesMojo extends AbstractMojo {

  @Component private MavenProject project;

  @Component private RepositorySystem repositorySystem;

  @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
  private RepositorySystemSession repositorySystemSession;

  @Parameter(
      defaultValue = "${project.remoteProjectRepositories}",
      readonly = true,
      required = true)
  private List<RemoteRepository> remoteRepositories;

  /** Skips this goal entirely. */
  @Parameter(property = "updateVersions.skip", defaultValue = "false")
  private boolean skip;

  /** Whether {@code -SNAPSHOT} versions are offered as updates. */
  @Parameter(property = "updateVersions.allowSnapshots", defaultValue = "false")
  private boolean allowSnapshots;

  /**
   * Dependencies whose {@code groupId:artifactId:version} fully matches this regexp are left out of
   * the report entirely. Empty (the default) excludes nothing.
   */
  @Parameter(property = "updateVersions.ignoreDependenciesRegexp", defaultValue = "")
  private String ignoreDependenciesRegexp;

  @Override
  public void execute() {
    if (this.skip) {
      this.getLog().info("update-versions: skipped");
      return;
    }
    if (CiDetector.isRunningInCi()) {
      this.getLog()
          .info(
              "update-versions: running in CI, saving time by not showing updatable dependencies");
      return;
    }

    final BomReader bomReader =
        new BomReader(
            this.repositorySystem,
            this.repositorySystemSession,
            this.remoteRepositories,
            this.getLog());
    final OriginResolver originResolver = new OriginResolver(this.project, bomReader);
    final AvailableVersionFinder versionFinder =
        new AvailableVersionFinder(
            this.repositorySystem,
            this.repositorySystemSession,
            this.remoteRepositories,
            this.allowSnapshots);

    final List<UpdateCandidate> candidates = new ArrayList<>();
    for (final Dependency dependency : this.project.getDependencies()) {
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
          this.ignoreDependenciesRegexp)) {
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
              resolution.isLocal()));
    }

    this.getLog().info(new ReportPrinter().render(candidates));
  }
}
