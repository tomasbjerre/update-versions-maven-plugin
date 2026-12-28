package se.bjurr.updateversions.plugin;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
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
import se.bjurr.updateversions.plugin.internal.VersionLookup;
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
 *
 * <p>The lookups start as soon as the projects have been read and run in the background while the
 * build itself runs, so that by the end of the build the report is usually ready to print.
 */
@Named("update-versions")
@Singleton
public class ShowUpdatesAtEndOfBuild extends AbstractMavenLifecycleParticipant {
  private static final Logger LOG = LoggerFactory.getLogger(ShowUpdatesAtEndOfBuild.class);
  private static final String PLUGIN_KEY = "se.bjurr.updateversions:update-versions-maven-plugin";

  /** The report being worked out in the background, kept in the repository session's data. */
  private static final String PENDING_REPORT_KEY = "se.bjurr.updateversions.pendingReport";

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
    if (CiDetector.isRunningInCi()) {
      session.getRepositorySession().getData().set(EndOfBuild.SKIPPED_IN_CI_KEY, Boolean.TRUE);
      return;
    }
    session.getRepositorySession().getData().set(EndOfBuild.DEFERRED_KEY, Boolean.TRUE);
    try {
      session
          .getRepositorySession()
          .getData()
          .set(PENDING_REPORT_KEY, this.startReport(session));
    } catch (final RuntimeException e) {
      // Not fatal: the report is worked out at the end of the build instead.
      LOG.debug("update-versions: could not start looking for updates early", e);
    }
  }

  @Override
  public void afterSessionEnd(final MavenSession session) {
    if (session.getResult().hasExceptions()) {
      VersionLookup.forSession(this.repositorySystem, session.getRepositorySession()).cancel();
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
      final String report = this.pendingOrNewReport(session).join();
      if (report != null) {
        LOG.info(report);
      }
    } catch (final RuntimeException e) {
      final Throwable cause =
          e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
      LOG.warn("update-versions: could not check for updates: " + cause.getMessage(), cause);
    }
  }

  private CompletableFuture<String> pendingOrNewReport(final MavenSession session) {
    final Object pending = session.getRepositorySession().getData().get(PENDING_REPORT_KEY);
    if (pending instanceof CompletableFuture) {
      @SuppressWarnings("unchecked")
      final CompletableFuture<String> report = (CompletableFuture<String>) pending;
      return report;
    }
    return this.startReport(session);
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

  /**
   * Starts working out the report in the background. Completes with the text to log, or with
   * {@code null} if every project is skipped.
   */
  private CompletableFuture<String> startReport(final MavenSession session) {
    final VersionLookup lookup =
        VersionLookup.forSession(this.repositorySystem, session.getRepositorySession());
    return lookup.supplyAsync(() -> this.findAll(session)).thenCompose(found -> found);
  }

  private CompletableFuture<String> findAll(final MavenSession session) {
    final Set<String> reactorPoms = new HashSet<>();
    for (final MavenProject project : session.getProjects()) {
      reactorPoms.add(UpdateFinder.gav(project));
    }
    final UpdateFinder finder =
        new UpdateFinder(this.repositorySystem, session.getRepositorySession());
    final List<CompletableFuture<List<UpdateCandidate>>> perProject = new ArrayList<>();
    for (final MavenProject project : session.getProjects()) {
      if (Boolean.parseBoolean(setting(session, project, "skip", "false"))) {
        continue;
      }
      final boolean allowSnapshots =
          Boolean.parseBoolean(setting(session, project, "allowSnapshots", "false"));
      final String ignoreDependenciesRegexp =
          setting(session, project, "ignoreDependenciesRegexp", "");
      final String excludes = setting(session, project, "excludes", "excludes", "");
      perProject.add(
          finder.findAsync(
              project, reactorPoms, allowSnapshots, ignoreDependenciesRegexp, excludes));
    }
    if (perProject.isEmpty()) {
      return CompletableFuture.completedFuture(null);
    }
    final String mvnCommand = WrapperDetector.mvnCommand(session.getExecutionRootDirectory());
    return CompletableFuture.allOf(perProject.toArray(new CompletableFuture<?>[0]))
        .thenApply(
            done -> {
              final List<UpdateCandidate> candidates = new ArrayList<>();
              for (final CompletableFuture<List<UpdateCandidate>> found : perProject) {
                candidates.addAll(found.join());
              }
              return new ReportPrinter().render(EndOfBuild.merge(candidates), mvnCommand);
            });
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
    return setting(session, project, parameter, "updateVersions." + parameter, defaultValue);
  }

  private static String setting(
      final MavenSession session,
      final MavenProject project,
      final String parameter,
      final String property,
      final String defaultValue) {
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
