package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import se.bjurr.updateversions.plugin.model.ArtifactKind;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

class ReportPrinterTest {

  @Test
  void rendersDirectAndFromParentWithOneCommandEach() {
    final List<UpdateCandidate> candidates =
        List.of(
            new UpdateCandidate(
                "com.google.guava",
                "guava",
                "20.0",
                "33.8.0-jre",
                DependencyOrigin.DIRECT,
                true,
                ArtifactKind.DEPENDENCY),
            new UpdateCandidate(
                "org.apache.commons",
                "commons-lang3",
                "3.1",
                "3.22.0",
                DependencyOrigin.PARENT,
                false,
                ArtifactKind.DEPENDENCY),
            new UpdateCandidate(
                "commons-io",
                "commons-io",
                "2.6",
                "2.22.0",
                DependencyOrigin.DEPENDENCY_MANAGEMENT,
                false,
                ArtifactKind.DEPENDENCY),
            new UpdateCandidate(
                "com.fasterxml.jackson.core",
                "jackson-databind",
                "2.9.0",
                "2.23.0",
                DependencyOrigin.BOM,
                false,
                ArtifactKind.DEPENDENCY),
            new UpdateCandidate(
                "com.spotify.fmt",
                "fmt-maven-plugin",
                "2.28",
                "2.29",
                DependencyOrigin.DIRECT,
                true,
                ArtifactKind.PLUGIN));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies and plugins can be updated!

Direct:

  📦 com.google.guava:guava 20.0 -> 33.8.0-jre
  📦 com.spotify.fmt:fmt-maven-plugin 2.28 -> 2.29 (plugin)

  Update with:

    mvn versions:use-latest-releases

From parent:

  📦 org.apache.commons:commons-lang3 3.1 -> 3.22.0 (inherited)
  📦 commons-io:commons-io 2.6 -> 2.22.0 (dependencyManagement)
  📦 com.fasterxml.jackson.core:jackson-databind 2.9.0 -> 2.23.0 (imported BOM)

  Update with:

    mvn versions:update-parent""");
  }

  @Test
  void taggsLocallyManagedDependenciesUnderDirectToo() {
    final List<UpdateCandidate> candidates =
        List.of(
            new UpdateCandidate(
                "com.google.guava",
                "guava",
                "20.0",
                "33.8.0-jre",
                DependencyOrigin.DIRECT,
                true,
                ArtifactKind.DEPENDENCY),
            new UpdateCandidate(
                "commons-io",
                "commons-io",
                "2.6",
                "2.22.0",
                DependencyOrigin.DEPENDENCY_MANAGEMENT,
                true,
                ArtifactKind.DEPENDENCY));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies and plugins can be updated!

Direct:

  📦 com.google.guava:guava 20.0 -> 33.8.0-jre
  📦 commons-io:commons-io 2.6 -> 2.22.0 (dependencyManagement)

  Update with:

    mvn versions:use-latest-releases""");
  }

  @Test
  void pluginManagedVersionIsLabelledPluginManagement() {
    final List<UpdateCandidate> candidates =
        List.of(
            new UpdateCandidate(
                "com.spotify.fmt",
                "fmt-maven-plugin",
                "2.28",
                "2.29",
                DependencyOrigin.DEPENDENCY_MANAGEMENT,
                true,
                ArtifactKind.PLUGIN));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies and plugins can be updated!

Direct:

  📦 com.spotify.fmt:fmt-maven-plugin 2.28 -> 2.29 (pluginManagement)

  Update with:

    mvn versions:use-latest-releases""");
  }

  @Test
  void rendersUpToDateMessageWhenNothingToUpdate() {
    final String actual = new ReportPrinter().render(List.of());

    assertThat(actual).isEqualTo("✅ update-versions: all dependencies and plugins are up to date");
  }

  @Test
  void listsDependenciesInheritedFromAParentInTheSameBuildUnderDirect() {
    final List<UpdateCandidate> candidates =
        List.of(
            new UpdateCandidate(
                "org.apache.commons",
                "commons-lang3",
                "3.1",
                "3.22.0",
                DependencyOrigin.PARENT,
                true,
                ArtifactKind.DEPENDENCY));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies and plugins can be updated!

Direct:

  📦 org.apache.commons:commons-lang3 3.1 -> 3.22.0 (inherited)

  Update with:

    mvn versions:use-latest-releases""");
  }
}
