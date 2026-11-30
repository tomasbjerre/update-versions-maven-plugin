package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Model;
import org.apache.maven.plugin.logging.SystemStreamLog;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.Test;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;

class OriginResolverTest {

  private static Dependency dependency(
      final String groupId, final String artifactId, final String version) {
    final Dependency dependency = new Dependency();
    dependency.setGroupId(groupId);
    dependency.setArtifactId(artifactId);
    dependency.setVersion(version);
    return dependency;
  }

  private static MavenProject project(
      final String groupId, final String artifactId, final String version, final Model model) {
    model.setGroupId(groupId);
    model.setArtifactId(artifactId);
    model.setVersion(version);
    final MavenProject project = new MavenProject(model);
    project.setOriginalModel(model);
    return project;
  }

  private static OriginResolver resolverFor(final MavenProject project) {
    final BomReader bomReader =
        new BomReader(null, null, Collections.emptyList(), new SystemStreamLog());
    return new OriginResolver(project, bomReader);
  }

  @Test
  void directDependencyIsDirectAndLocal() {
    final Model model = new Model();
    model.setDependencies(List.of(dependency("org.apache.commons", "commons-lang3", "3.1")));
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolve("org.apache.commons", "commons-lang3");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.DIRECT);
    assertThat(resolution.isLocal()).isTrue();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-app:1.0");
  }

  @Test
  void dependencyDeclaredOnlyInParentIsInheritedAndNotLocal() {
    final Model parentModel = new Model();
    parentModel.setDependencies(List.of(dependency("org.apache.commons", "commons-lang3", "3.1")));
    final MavenProject parentProject = project("com.example", "my-parent", "1.0", parentModel);

    final Model childModel = new Model();
    childModel.setDependencies(new ArrayList<>());
    final MavenProject childProject = project("com.example", "my-app", "1.0", childModel);
    childProject.setParent(parentProject);

    final OriginResolver.Resolution resolution =
        resolverFor(childProject).resolve("org.apache.commons", "commons-lang3");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.PARENT);
    assertThat(resolution.isLocal()).isFalse();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-parent:1.0");
  }

  @Test
  void versionlessDependencyManagedLocallyIsDependencyManagementAndLocal() {
    final Model model = new Model();
    model.setDependencies(List.of(dependency("org.apache.commons", "commons-lang3", null)));
    final DependencyManagement dependencyManagement = new DependencyManagement();
    dependencyManagement.setDependencies(
        List.of(dependency("org.apache.commons", "commons-lang3", "3.1")));
    model.setDependencyManagement(dependencyManagement);
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolve("org.apache.commons", "commons-lang3");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.DEPENDENCY_MANAGEMENT);
    assertThat(resolution.isLocal()).isTrue();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-app:1.0");
  }

  @Test
  void undeclaredDependencyIsNull() {
    final Model model = new Model();
    model.setDependencies(new ArrayList<>());
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    assertThat(resolverFor(project).resolve("org.apache.commons", "commons-lang3")).isNull();
  }
}
