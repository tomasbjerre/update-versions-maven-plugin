package se.bjurr.updateversions.plugin.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.SessionData;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.VersionRangeRequest;
import org.eclipse.aether.resolution.VersionRangeResolutionException;
import org.eclipse.aether.resolution.VersionRangeResult;
import org.eclipse.aether.version.Version;

/**
 * Looks up the versions available above a given version, several at a time, and remembers the
 * answers for the rest of the Maven session.
 *
 * <p>Each lookup is a {@code resolveVersionRange}, which reads {@code maven-metadata.xml} from
 * every remote repository, so it is bound by network round trips rather than CPU. Running them in
 * parallel, and asking only once per artifact when several modules share a dependency, is what
 * keeps the report quick.
 *
 * <p>One instance is kept per {@link RepositorySystemSession}, in its {@link SessionData}, so that
 * the end-of-build extension and every {@code show-updates} execution of a build share it. Its
 * threads are daemon threads that stop after a few idle seconds, so nothing needs to be shut down
 * and nothing outlives the build, also in a long-lived JVM such as the Maven daemon.
 */
public final class VersionLookup {
  static final int THREADS = 8;
  private static final String SESSION_KEY = VersionLookup.class.getName();
  private static final AtomicInteger THREAD_COUNT = new AtomicInteger();

  private final RepositorySystem repositorySystem;
  private final RepositorySystemSession session;
  private final ThreadPoolExecutor executor;
  private final Map<String, CompletableFuture<List<Version>>> cache = new ConcurrentHashMap<>();
  private final BomReader.Cache bomCache = new BomReader.Cache();

  private VersionLookup(
      final RepositorySystem repositorySystem, final RepositorySystemSession session) {
    this.repositorySystem = repositorySystem;
    this.session = session;
    this.executor =
        new ThreadPoolExecutor(
            THREADS,
            THREADS,
            5,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            daemonThreads());
    this.executor.allowCoreThreadTimeOut(true);
  }

  /** The instance shared by everything in this Maven session. */
  public static VersionLookup forSession(
      final RepositorySystem repositorySystem, final RepositorySystemSession session) {
    final SessionData data = session.getData();
    while (true) {
      final Object existing = data.get(SESSION_KEY);
      if (existing instanceof VersionLookup) {
        return (VersionLookup) existing;
      }
      final VersionLookup created = new VersionLookup(repositorySystem, session);
      if (data.set(SESSION_KEY, existing, created)) {
        return created;
      }
    }
  }

  /** Caches of parsed BOMs, shared for the same reasons as the version lookups. */
  BomReader.Cache getBomCache() {
    return this.bomCache;
  }

  /** Runs a task on this lookup's threads. */
  public <T> CompletableFuture<T> supplyAsync(final Supplier<T> task) {
    return CompletableFuture.supplyAsync(task, this.executor);
  }

  /**
   * The versions above {@code currentVersion}, as the repositories report them, unfiltered. Asked
   * only once per artifact, type, version and set of repositories in a session; later calls share
   * the first call's answer. An artifact that can't be looked up gives an empty list.
   */
  public CompletableFuture<List<Version>> versionsAbove(
      final String groupId,
      final String artifactId,
      final String type,
      final String currentVersion,
      final List<RemoteRepository> remoteRepositories) {
    final String effectiveType = type == null ? "jar" : type;
    final List<RemoteRepository> repositories = new ArrayList<>(remoteRepositories);
    final String key =
        groupId
            + ":"
            + artifactId
            + ":"
            + effectiveType
            + ":"
            + currentVersion
            + "@"
            + repositoriesKey(repositories);
    final CompletableFuture<List<Version>> existing = this.cache.get(key);
    if (existing != null) {
      return existing;
    }
    final CompletableFuture<List<Version>> created = new CompletableFuture<>();
    final CompletableFuture<List<Version>> raced = this.cache.putIfAbsent(key, created);
    if (raced != null) {
      return raced;
    }
    try {
      this.executor.execute(
          () -> {
            try {
              created.complete(
                  this.resolve(groupId, artifactId, effectiveType, currentVersion, repositories));
            } catch (final RuntimeException e) {
              created.completeExceptionally(e);
            }
          });
    } catch (final RuntimeException e) {
      // Rejected because cancel() was called: the report is not going to be printed anyway.
      created.completeExceptionally(e);
    }
    return created;
  }

  /**
   * Stops looking anything up, as when the build failed and no report will be printed. Lookups
   * already running are left to finish on their own.
   */
  public void cancel() {
    this.executor.shutdownNow();
  }

  private List<Version> resolve(
      final String groupId,
      final String artifactId,
      final String type,
      final String currentVersion,
      final List<RemoteRepository> repositories) {
    try {
      final VersionRangeRequest request =
          new VersionRangeRequest(
              new DefaultArtifact(groupId, artifactId, type, "(" + currentVersion + ",)"),
              repositories,
              null);
      final VersionRangeResult result =
          this.repositorySystem.resolveVersionRange(this.session, request);
      return Collections.unmodifiableList(new ArrayList<>(result.getVersions()));
    } catch (final VersionRangeResolutionException e) {
      return Collections.emptyList();
    }
  }

  private static String repositoriesKey(final List<RemoteRepository> repositories) {
    final StringBuilder key = new StringBuilder();
    for (final RemoteRepository repository : repositories) {
      key.append(repository.getId()).append('=').append(repository.getUrl()).append(',');
    }
    return key.toString();
  }

  private static ThreadFactory daemonThreads() {
    return runnable -> {
      final Thread thread =
          new Thread(runnable, "update-versions-lookup-" + THREAD_COUNT.incrementAndGet());
      thread.setDaemon(true);
      return thread;
    };
  }
}
