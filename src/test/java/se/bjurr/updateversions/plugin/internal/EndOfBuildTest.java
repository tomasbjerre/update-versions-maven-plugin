package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import se.bjurr.updateversions.plugin.model.ArtifactKind;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

class EndOfBuildTest {

  @Test
  void lifecyclePhasesOtherThanCleanAreBuilds() {
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("verify"))).isTrue();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("package"))).isTrue();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("clean", "install"))).isTrue();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("validate"))).isTrue();
  }

  @Test
  void cleanAndPlainPluginGoalsAreNotBuilds() {
    assertThat(EndOfBuild.runsBuildLifecycle(List.of())).isFalse();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("clean"))).isFalse();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("pre-clean", "clean", "post-clean")))
        .isFalse();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("update-versions:show-updates"))).isFalse();
    assertThat(EndOfBuild.runsBuildLifecycle(List.of("clean", "dependency:tree"))).isFalse();
  }

  @Test
  void mergeDropsDuplicatesFromSeveralModules() {
    final UpdateCandidate guava =
        new UpdateCandidate(
            "com.google.guava",
            "guava",
            "20.0",
            "33.8.0-jre",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.DEPENDENCY);
    final UpdateCandidate sameGuava =
        new UpdateCandidate(
            "com.google.guava",
            "guava",
            "20.0",
            "33.8.0-jre",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.DEPENDENCY);
    final UpdateCandidate otherGuava =
        new UpdateCandidate(
            "com.google.guava",
            "guava",
            "30.0-jre",
            "33.8.0-jre",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.DEPENDENCY);

    assertThat(EndOfBuild.merge(List.of(guava, sameGuava, otherGuava)))
        .containsExactly(guava, otherGuava);
  }

  @Test
  void mergeKeepsOnlyTheParentsOwnEntryForWhatChildrenInheritFromIt() {
    final UpdateCandidate inParent =
        new UpdateCandidate(
            "com.example",
            "lib",
            "1.0",
            "2.0",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.DEPENDENCY);
    final UpdateCandidate inheritedByChild =
        new UpdateCandidate(
            "com.example",
            "lib",
            "1.0",
            "2.0",
            DependencyOrigin.PARENT,
            true,
            ArtifactKind.DEPENDENCY);
    final UpdateCandidate inheritedFromOutside =
        new UpdateCandidate(
            "com.example",
            "lib",
            "1.0",
            "2.0",
            DependencyOrigin.PARENT,
            false,
            ArtifactKind.DEPENDENCY);

    assertThat(EndOfBuild.merge(List.of(inheritedByChild, inParent, inheritedFromOutside)))
        .containsExactly(inParent, inheritedFromOutside);
  }

  @Test
  void mergeTreatsADependencyAndAPluginWithTheSameGaAsDistinct() {
    final UpdateCandidate dependency =
        new UpdateCandidate(
            "com.example",
            "thing",
            "1.0",
            "2.0",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.DEPENDENCY);
    final UpdateCandidate plugin =
        new UpdateCandidate(
            "com.example",
            "thing",
            "1.0",
            "2.0",
            DependencyOrigin.DIRECT,
            true,
            ArtifactKind.PLUGIN);

    assertThat(EndOfBuild.merge(List.of(dependency, plugin))).containsExactly(dependency, plugin);
  }
}
