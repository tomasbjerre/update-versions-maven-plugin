package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.eclipse.aether.DefaultSessionData;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.SessionData;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.VersionRangeRequest;
import org.eclipse.aether.resolution.VersionRangeResult;
import org.eclipse.aether.version.Version;
import org.junit.jupiter.api.Test;

class VersionLookupTest {
  private static final List<RemoteRepository> REPOSITORIES =
      List.of(new RemoteRepository.Builder("central", "default", "https://example.org/m2").build());

  /** A version that compares by its dot-separated numbers, enough for these tests. */
  private static final class TestVersion implements Version {
    private final String value;

    TestVersion(final String value) {
      this.value = value;
    }

    @Override
    public int compareTo(final Version other) {
      final String[] mine = this.value.split("\\.");
      final String[] theirs = other.toString().split("\\.");
      for (int i = 0; i < Math.max(mine.length, theirs.length); i++) {
        final int a = i < mine.length ? Integer.parseInt(mine[i].replaceAll("\\D.*", "")) : 0;
        final int b = i < theirs.length ? Integer.parseInt(theirs[i].replaceAll("\\D.*", "")) : 0;
        if (a != b) {
          return Integer.compare(a, b);
        }
      }
      return 0;
    }

    @Override
    public boolean equals(final Object other) {
      return other instanceof TestVersion && ((TestVersion) other).value.equals(this.value);
    }

    @Override
    public int hashCode() {
      return this.value.hashCode();
    }

    @Override
    public String toString() {
      return this.value;
    }
  }

  private static RepositorySystemSession session() {
    final SessionData data = new DefaultSessionData();
    return (RepositorySystemSession)
        Proxy.newProxyInstance(
            VersionLookupTest.class.getClassLoader(),
            new Class<?>[] {RepositorySystemSession.class},
            (proxy, method, args) -> "getData".equals(method.getName()) ? data : null);
  }

  /** A repository system that answers every version range with the given versions. */
  private static RepositorySystem repositorySystem(
      final AtomicInteger calls, final long delayMillis, final String... versions) {
    return (RepositorySystem)
        Proxy.newProxyInstance(
            VersionLookupTest.class.getClassLoader(),
            new Class<?>[] {RepositorySystem.class},
            (proxy, method, args) -> {
              if (!"resolveVersionRange".equals(method.getName())) {
                throw new UnsupportedOperationException(method.getName());
              }
              calls.incrementAndGet();
              Thread.sleep(delayMillis);
              final VersionRangeResult result =
                  new VersionRangeResult((VersionRangeRequest) args[1]);
              for (final String version : versions) {
                result.addVersion(new TestVersion(version));
              }
              return result;
            });
  }

  @Test
  void sameLookupIsOnlyAskedOnce() {
    final AtomicInteger calls = new AtomicInteger();
    final RepositorySystemSession session = session();
    final VersionLookup lookup =
        VersionLookup.forSession(repositorySystem(calls, 50, "1.1", "1.2"), session);

    final List<CompletableFuture<List<Version>>> results = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      results.add(lookup.versionsAbove("g", "a", "jar", "1.0", REPOSITORIES));
    }

    for (final CompletableFuture<List<Version>> result : results) {
      assertThat(result.join()).extracting(Object::toString).containsExactly("1.1", "1.2");
    }
    assertThat(calls.get()).isEqualTo(1);
  }

  @Test
  void differentArtifactsAreLookedUpSeparately() {
    final AtomicInteger calls = new AtomicInteger();
    final VersionLookup lookup =
        VersionLookup.forSession(repositorySystem(calls, 0, "2.0"), session());

    lookup.versionsAbove("g", "a", "jar", "1.0", REPOSITORIES).join();
    lookup.versionsAbove("g", "b", "jar", "1.0", REPOSITORIES).join();
    lookup.versionsAbove("g", "a", "jar", "1.5", REPOSITORIES).join();

    assertThat(calls.get()).isEqualTo(3);
  }

  @Test
  void lookupsRunInParallel() {
    final AtomicInteger calls = new AtomicInteger();
    final long delay = 300;
    final VersionLookup lookup =
        VersionLookup.forSession(repositorySystem(calls, delay, "2.0"), session());

    final long start = System.nanoTime();
    final List<CompletableFuture<List<Version>>> results = new ArrayList<>();
    for (int i = 0; i < VersionLookup.THREADS; i++) {
      results.add(lookup.versionsAbove("g", "artifact-" + i, "jar", "1.0", REPOSITORIES));
    }
    results.forEach(CompletableFuture::join);
    final long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

    assertThat(calls.get()).isEqualTo(VersionLookup.THREADS);
    // One after another this would take THREADS * delay.
    assertThat(elapsedMillis).isLessThan(delay * VersionLookup.THREADS / 2);
  }

  @Test
  void oneInstancePerSession() {
    final AtomicInteger calls = new AtomicInteger();
    final RepositorySystem repositorySystem = repositorySystem(calls, 0);
    final RepositorySystemSession session = session();

    assertThat(VersionLookup.forSession(repositorySystem, session))
        .isSameAs(VersionLookup.forSession(repositorySystem, session));
    assertThat(VersionLookup.forSession(repositorySystem, session))
        .isNotSameAs(VersionLookup.forSession(repositorySystem, session()));
  }

  @Test
  void newestSkipsSnapshotsAndUnstableVersions() {
    final List<Version> versions =
        List.of(
            new TestVersion("1.1"),
            new TestVersion("1.3-SNAPSHOT"),
            new TestVersion("1.2"),
            new TestVersion("2.0-beta1"));

    assertThat(AvailableVersionFinder.newest(versions, false)).isEqualTo("1.2");
    assertThat(AvailableVersionFinder.newest(List.of(), false)).isNull();
  }
}
