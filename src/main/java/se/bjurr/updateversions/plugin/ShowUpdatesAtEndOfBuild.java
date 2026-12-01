package se.bjurr.updateversions.plugin;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Plugin;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.eclipse.aether.RepositorySystem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.bjurr.updateversions.plugin.internal.CiDetector;
import se.bjurr.updateversions.plugin.internal.EndOfBuild;
import se.bjurr.updateversions.plugin.internal.ReportPrinter;
import se.bjurr.updateversions.plugin.internal.UpdateFinder;
import se.bjurr.updateversions.plugin.internal.WrapperDetector;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

/**
 * Prints the report as the very last thing Maven logs, after {@code BUILD SUCCESS}, whatever
 * lifecycle phase was run. Active when the plugin is declared with {@code
 * <extensions>true</extensions>}.
 *
 * <p>All modules in the build are merged into one report. It is not printed when:
 *
 * <ul>
 *   <li>the build failed,
 *   <li>only the {@code clean} lifecycle, or only plain plugin goals, were run,
 *   <li>Maven runs with {@code -q}, in which case nothing is resolved either,
 *   <li>running in CI, in which case a line saying so is printed instead,
 *   <li>{@code skip} is set.
 * </ul>
 */
@Named("update-versions")
@Singleton
public class ShowUpdatesAtEndOfBuild extends AbstractMavenLifecycleParticipant {
  private static final Logger LOG = LoggerFactory.getLogger(ShowUpdatesAtEndOfBuild.class);
  private static final String PLUGIN_KEY = "se.bjurr.updateversions:update-versions-maven-plugin";

  private final RepositorySystem repositorySystem;

  @Inject
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification = "RepositorySystem is a Maven-managed component, not a copyable value object")
  public ShowUpdatesAtEndOfBuild(final RepositorySystem repositorySystem) {
    this.repositorySystem = repositorySystem;
  }

  @Override
  public void afterProjectsRead(final MavenSession session) {
    if (!LOG.isInfoEnabled() || !this.runsBuildLifecycle(session)) {
      return;
    }
    final String key =
        CiDetector.isRunningInCi() ? EndOfBuild.SKIPPED_IN_CI_KEY : EndOfBuild.DEFERRED_KEY;
    session.getRepositorySession().getData().set(key, Boolean.TRUE);
  }

  @Override
  public void afterSessionEnd(final MavenSession session) {
    if (session.getResult().hasExceptions()) {
      return;
    }
    if (EndOfBuild.isSkippedInCi(session.getRepositorySession())) {
      LOG.info(EndOfBuild.SKIPPED_IN_CI_MESSAGE);
      return;
    }
    if (!EndOfBuild.isDeferred(session.getRepositorySession())) {
      return;
    }
    try {
      this.report(session);
    } catch (final RuntimeException e) {
      LOG.warn("update-versions: could not check for updates: " + e.getMessage(), e);
    }
  }

  private boolean runsBuildLifecycle(final MavenSession session) {
    List<String> goals = session.getGoals();
    if (goals.isEmpty() && session.getTopLevelProject() != null) {
      final String defaultGoal = session.getTopLevelProject().getDefaultGoal();
      if (defaultGoal != null) {
        goals = Arrays.asList(defaultGoal.trim().split("\\s+"));
      }
    }
    return EndOfBuild.runsBuildLifecycle(goals);
  }

  private void report(final MavenSession session) {
    final Set<String> reactorPoms = new HashSet<>();
    for (final MavenProject project : session.getProjects()) {
      reactorPoms.add(UpdateFinder.gav(project));
    }
    final UpdateFinder finder =
        new UpdateFinder(this.repositorySystem, session.getRepositorySession());
    final List<UpdateCandidate> candidates = new ArrayList<>();
    boolean checkedAny = false;
    for (final MavenProject project : session.getProjects()) {
      if (Boolean.parseBoolean(setting(session, project, "skip", "false"))) {
        continue;
      }
      checkedAny = true;
      final boolean allowSnapshots =
          Boolean.parseBoolean(setting(session, project, "allowSnapshots", "false"));
      final String ignoreDependenciesRegexp =
          setting(session, project, "ignoreDependenciesRegexp", "");
      candidates.addAll(
          finder.find(project, reactorPoms, allowSnapshots, ignoreDependenciesRegexp));
    }
    if (checkedAny) {
      final String mvnCommand = WrapperDetector.mvnCommand(session.getExecutionRootDirectory());
      LOG.info(new ReportPrinter().render(EndOfBuild.merge(candidates), mvnCommand));
    }
  }

  /**
   * Same precedence as a goal parameter: the plugin's {@code <configuration>}, then the {@code
   * -DupdateVersions.<parameter>} property, then a project property, then the default.
   */
  private static String setting(
      final MavenSession session,
      final MavenProject project,
      final String parameter,
      final String defaultValue) {
    final String property = "updateVersions." + parameter;
    final Plugin plugin = project.getPlugin(PLUGIN_KEY);
    if (plugin != null && plugin.getConfiguration() instanceof Xpp3Dom) {
      final Xpp3Dom child = ((Xpp3Dom) plugin.getConfiguration()).getChild(parameter);
      if (child != null && child.getValue() != null) {
        return child.getValue().trim();
      }
    }
    for (final String value :
        Arrays.asList(
            session.getUserProperties().getProperty(property),
            session.getSystemProperties().getProperty(property),
            project.getProperties().getProperty(property))) {
      if (value != null) {
        return value.trim();
      }
    }
    return defaultValue;
  }
}
