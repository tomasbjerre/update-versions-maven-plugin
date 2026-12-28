package se.bjurr.updateversions.plugin;

import java.util.List;
import java.util.Set;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import se.bjurr.updateversions.plugin.internal.CiDetector;
import se.bjurr.updateversions.plugin.internal.EndOfBuild;
import se.bjurr.updateversions.plugin.internal.ReportPrinter;
import se.bjurr.updateversions.plugin.internal.UpdateFinder;
import se.bjurr.updateversions.plugin.internal.WrapperDetector;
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
 *
 * <p>To have the report printed as the very last thing in the build instead, after {@code BUILD
 * SUCCESS} and whatever phase was run, declare the plugin with {@code
 * <extensions>true</extensions>} (see {@link ShowUpdatesAtEndOfBuild}). This goal then stays quiet
 * during the build.
 */
@Mojo(
    name = "show-updates",
    defaultPhase = LifecyclePhase.VERIFY,
    requiresProject = true,
    threadSafe = true)
public class ShowUpdatesMojo extends AbstractMojo {

  @Component private MavenProject project;

  @Component private MavenSession session;

  @Component private RepositorySystem repositorySystem;

  @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
  private RepositorySystemSession repositorySystemSession;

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

  /**
   * The same property as in {@code versions-maven-plugin}: comma separated {@code
   * groupId:artifactId:type:classifier:version} patterns to leave out of the report.
   */
  @Parameter(property = "excludes", defaultValue = "")
  private String excludes;

  @Override
  public void execute() {
    if (this.skip) {
      this.getLog().info("update-versions: skipped");
      return;
    }
    if (EndOfBuild.isDeferred(this.repositorySystemSession)) {
      this.getLog().debug("update-versions: will be shown at the end of the build");
      return;
    }
    if (EndOfBuild.isSkippedInCi(this.repositorySystemSession)) {
      this.getLog().debug("update-versions: skipping in CI will be logged at the end of the build");
      return;
    }
    if (CiDetector.isRunningInCi()) {
      this.getLog().info(EndOfBuild.SKIPPED_IN_CI_MESSAGE);
      return;
    }

    final List<UpdateCandidate> candidates =
        new UpdateFinder(this.repositorySystem, this.repositorySystemSession)
            .find(
                this.project,
                Set.of(UpdateFinder.gav(this.project)),
                this.allowSnapshots,
                this.ignoreDependenciesRegexp,
                this.excludes);
    final String mvnCommand = WrapperDetector.mvnCommand(this.session.getExecutionRootDirectory());
    this.getLog().info(new ReportPrinter().render(candidates, mvnCommand));
  }
}
