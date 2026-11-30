package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

class ReportPrinterTest {

  @Test
  void rendersDirectAndFromParentWithOneCommandEach() {
    final List<UpdateCandidate> candidates =
        List.of(
            new UpdateCandidate(
                "com.google.guava", "guava", "20.0", "33.8.0-jre", DependencyOrigin.DIRECT, true),
            new UpdateCandidate(
                "org.apache.commons",
                "commons-lang3",
                "3.1",
                "3.22.0",
                DependencyOrigin.PARENT,
                false),
            new UpdateCandidate(
                "commons-io",
                "commons-io",
                "2.6",
                "2.22.0",
                DependencyOrigin.DEPENDENCY_MANAGEMENT,
                false),
            new UpdateCandidate(
                "com.fasterxml.jackson.core",
                "jackson-databind",
                "2.9.0",
                "2.23.0",
                DependencyOrigin.BOM,
                false));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies can be updated!

Direct dependencies:

  📦 com.google.guava:guava 20.0 -> 33.8.0-jre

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
                "com.google.guava", "guava", "20.0", "33.8.0-jre", DependencyOrigin.DIRECT, true),
            new UpdateCandidate(
                "commons-io",
                "commons-io",
                "2.6",
                "2.22.0",
                DependencyOrigin.DEPENDENCY_MANAGEMENT,
                true));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies can be updated!

Direct dependencies:

  📦 com.google.guava:guava 20.0 -> 33.8.0-jre
  📦 commons-io:commons-io 2.6 -> 2.22.0 (dependencyManagement)

  Update with:

    mvn versions:use-latest-releases""");
  }

  @Test
  void rendersUpToDateMessageWhenNothingToUpdate() {
    final String actual = new ReportPrinter().render(List.of());

    assertThat(actual).isEqualTo("✅ update-versions: all dependencies are up to date");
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
                true));

    final String actual = new ReportPrinter().render(candidates);

    assertThat(actual)
        .isEqualTo(
"""

📝 Dependencies can be updated!

Direct dependencies:

  📦 org.apache.commons:commons-lang3 3.1 -> 3.22.0 (inherited)

  Update with:

    mvn versions:use-latest-releases""");
  }
}
