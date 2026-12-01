package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginManagement;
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

  private static Plugin plugin(
      final String groupId, final String artifactId, final String version) {
    final Plugin plugin = new Plugin();
    plugin.setGroupId(groupId);
    plugin.setArtifactId(artifactId);
    plugin.setVersion(version);
    return plugin;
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
    final BomReader bomReader = new BomReader(null, null, Collections.emptyList());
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
  void dependencyVersionExpressedAsPropertyIsFlagged() {
    final Model model = new Model();
    model.setDependencies(
        List.of(dependency("org.apache.commons", "commons-lang3", "${commons-lang3.version}")));
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolve("org.apache.commons", "commons-lang3");

    assertThat(resolution.isVersionProperty()).isTrue();
  }

  @Test
  void literalDependencyVersionIsNotFlaggedAsProperty() {
    final Model model = new Model();
    model.setDependencies(List.of(dependency("org.apache.commons", "commons-lang3", "3.1")));
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolve("org.apache.commons", "commons-lang3");

    assertThat(resolution.isVersionProperty()).isFalse();
  }

  @Test
  void undeclaredDependencyIsNull() {
    final Model model = new Model();
    model.setDependencies(new ArrayList<>());
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    assertThat(resolverFor(project).resolve("org.apache.commons", "commons-lang3")).isNull();
  }

  @Test
  void directPluginIsDirectAndLocal() {
    final Model model = new Model();
    final Build build = new Build();
    build.setPlugins(List.of(plugin("com.spotify.fmt", "fmt-maven-plugin", "2.28")));
    model.setBuild(build);
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolvePlugin("com.spotify.fmt", "fmt-maven-plugin");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.DIRECT);
    assertThat(resolution.isLocal()).isTrue();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-app:1.0");
  }

  @Test
  void pluginVersionExpressedAsPropertyIsFlagged() {
    final Model model = new Model();
    final Build build = new Build();
    build.setPlugins(List.of(plugin("com.spotify.fmt", "fmt-maven-plugin", "${fmt.version}")));
    model.setBuild(build);
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolvePlugin("com.spotify.fmt", "fmt-maven-plugin");

    assertThat(resolution.isVersionProperty()).isTrue();
  }

  @Test
  void pluginDeclaredOnlyInParentIsInheritedAndNotLocal() {
    final Model parentModel = new Model();
    final Build parentBuild = new Build();
    parentBuild.setPlugins(List.of(plugin("com.spotify.fmt", "fmt-maven-plugin", "2.28")));
    parentModel.setBuild(parentBuild);
    final MavenProject parentProject = project("com.example", "my-parent", "1.0", parentModel);

    final Model childModel = new Model();
    final MavenProject childProject = project("com.example", "my-app", "1.0", childModel);
    childProject.setParent(parentProject);

    final OriginResolver.Resolution resolution =
        resolverFor(childProject).resolvePlugin("com.spotify.fmt", "fmt-maven-plugin");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.PARENT);
    assertThat(resolution.isLocal()).isFalse();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-parent:1.0");
  }

  @Test
  void versionlessPluginManagedLocallyIsDependencyManagementAndLocal() {
    final Model model = new Model();
    final Build build = new Build();
    build.setPlugins(List.of(plugin("com.spotify.fmt", "fmt-maven-plugin", null)));
    final PluginManagement pluginManagement = new PluginManagement();
    pluginManagement.setPlugins(List.of(plugin("com.spotify.fmt", "fmt-maven-plugin", "2.28")));
    build.setPluginManagement(pluginManagement);
    model.setBuild(build);
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolvePlugin("com.spotify.fmt", "fmt-maven-plugin");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.DEPENDENCY_MANAGEMENT);
    assertThat(resolution.isLocal()).isTrue();
    assertThat(resolution.getRunLocation()).isEqualTo("com.example:my-app:1.0");
  }

  @Test
  void pluginWithDefaultGroupIdIsFoundWithoutIt() {
    final Model model = new Model();
    final Build build = new Build();
    final Plugin noGroupId = plugin(null, "maven-compiler-plugin", "3.13.0");
    build.setPlugins(List.of(noGroupId));
    model.setBuild(build);
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    final OriginResolver.Resolution resolution =
        resolverFor(project).resolvePlugin("org.apache.maven.plugins", "maven-compiler-plugin");

    assertThat(resolution.getOrigin()).isEqualTo(DependencyOrigin.DIRECT);
  }

  @Test
  void undeclaredPluginIsNull() {
    final Model model = new Model();
    final MavenProject project = project("com.example", "my-app", "1.0", model);

    assertThat(resolverFor(project).resolvePlugin("com.spotify.fmt", "fmt-maven-plugin")).isNull();
  }
}
