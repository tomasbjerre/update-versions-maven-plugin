package se.bjurr.updateversions.plugin.internal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.maven.model.Build;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Model;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginManagement;
import org.apache.maven.project.MavenProject;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;

/**
 * Works out, for a dependency or plugin that is actually in effect on a {@link MavenProject}, where
 * it (or the version it resolves to) was declared: directly in this module's own {@code pom.xml},
 * inherited from a parent POM's {@code <dependencies>} or {@code <build><plugins>}, a {@code
 * <dependencyManagement>}/{@code <pluginManagement>} entry, or (for dependencies only) a BOM
 * imported through one.
 *
 * <p>This walks the project's own, uninterpolated {@link MavenProject#getOriginalModel()} at each
 * level of the parent chain, so it can still see {@code <scope>import</scope>} entries that Maven
 * itself would otherwise have already expanded away in the effective model. It does not evaluate
 * profiles.
 */
public class OriginResolver {
  private static final Pattern SINGLE_PROPERTY = Pattern.compile("^\\$\\{([^}]+)\\}$");
  private static final String DEFAULT_PLUGIN_GROUP_ID = "org.apache.maven.plugins";

  private final MavenProject project;
  private final BomReader bomReader;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification = "MavenProject is a Maven-managed component, not a copyable value object")
  public OriginResolver(final MavenProject project, final BomReader bomReader) {
    this.project = project;
    this.bomReader = bomReader;
  }

  /**
   * Resolution for one {@code groupId:artifactId}, or {@code null} if it isn't declared anywhere.
   */
  public static final class Resolution {
    private final DependencyOrigin origin;
    private final String runLocation;
    private final boolean local;
    private final boolean versionIsProperty;

    Resolution(final DependencyOrigin origin, final String runLocation, final boolean local) {
      this(origin, runLocation, local, false);
    }

    Resolution(
        final DependencyOrigin origin,
        final String runLocation,
        final boolean local,
        final boolean versionIsProperty) {
      this.origin = origin;
      this.runLocation = runLocation;
      this.local = local;
      this.versionIsProperty = versionIsProperty;
    }

    public DependencyOrigin getOrigin() {
      return this.origin;
    }

    /** The plain {@code groupId:artifactId:version} of the pom that controls this version. */
    public String getRunLocation() {
      return this.runLocation;
    }

    /** Whether that pom is this module's own {@code pom.xml}, as opposed to an ancestor. */
    public boolean isLocal() {
      return this.local;
    }

    /**
     * Whether the declaration that controls this version uses a {@code ${property}} placeholder
     * rather than a literal version string.
     */
    public boolean isVersionProperty() {
      return this.versionIsProperty;
    }
  }

  public Resolution resolve(final String groupId, final String artifactId) {
    MavenProject level = this.project;
    while (level != null) {
      final Model original = level.getOriginalModel();
      final Dependency declared = find(original.getDependencies(), groupId, artifactId);
      if (declared != null) {
        final boolean isSelf = level == this.project;
        if (declared.getVersion() != null && !declared.getVersion().trim().isEmpty()) {
          return new Resolution(
              isSelf ? DependencyOrigin.DIRECT : DependencyOrigin.PARENT,
              gav(level),
              isSelf,
              isPropertyVersion(declared.getVersion()));
        }
        final Resolution managed = this.findManagedVersion(level, groupId, artifactId);
        if (managed != null) {
          return managed;
        }
        return new Resolution(
            isSelf ? DependencyOrigin.DIRECT : DependencyOrigin.PARENT, gav(level), isSelf);
      }
      level = level.getParent();
    }
    return null;
  }

  /** Same as {@link #resolve}, but for a {@code <build><plugins>} entry instead of a dependency. */
  public Resolution resolvePlugin(final String groupId, final String artifactId) {
    MavenProject level = this.project;
    while (level != null) {
      final Build build = level.getOriginalModel().getBuild();
      final Plugin declared =
          build == null ? null : findPlugin(build.getPlugins(), groupId, artifactId);
      if (declared != null) {
        final boolean isSelf = level == this.project;
        if (declared.getVersion() != null && !declared.getVersion().trim().isEmpty()) {
          return new Resolution(
              isSelf ? DependencyOrigin.DIRECT : DependencyOrigin.PARENT,
              gav(level),
              isSelf,
              isPropertyVersion(declared.getVersion()));
        }
        final Resolution managed = this.findManagedPluginVersion(level, groupId, artifactId);
        if (managed != null) {
          return managed;
        }
        return new Resolution(
            isSelf ? DependencyOrigin.DIRECT : DependencyOrigin.PARENT, gav(level), isSelf);
      }
      level = level.getParent();
    }
    return null;
  }

  private Resolution findManagedVersion(
      final MavenProject fromLevel, final String groupId, final String artifactId) {
    MavenProject level = fromLevel;
    while (level != null) {
      final Model original = level.getOriginalModel();
      final DependencyManagement dependencyManagement = original.getDependencyManagement();
      if (dependencyManagement != null) {
        final Dependency direct =
            findManaged(dependencyManagement.getDependencies(), groupId, artifactId);
        if (direct != null) {
          return new Resolution(
              DependencyOrigin.DEPENDENCY_MANAGEMENT,
              gav(level),
              level == this.project,
              isPropertyVersion(direct.getVersion()));
        }
        for (final Dependency entry : dependencyManagement.getDependencies()) {
          if (isImport(entry)) {
            final String bomVersion = interpolateWithProjectProperties(level, entry.getVersion());
            final Map<String, String> managed =
                this.bomReader.readManagedVersions(
                    entry.getGroupId(), entry.getArtifactId(), bomVersion);
            final String version = managed.get(groupId + ":" + artifactId);
            if (version != null) {
              return new Resolution(DependencyOrigin.BOM, gav(level), level == this.project);
            }
          }
        }
      }
      level = level.getParent();
    }
    return null;
  }

  private Resolution findManagedPluginVersion(
      final MavenProject fromLevel, final String groupId, final String artifactId) {
    MavenProject level = fromLevel;
    while (level != null) {
      final Build build = level.getOriginalModel().getBuild();
      final PluginManagement pluginManagement = build == null ? null : build.getPluginManagement();
      if (pluginManagement != null) {
        final Plugin managed = findPlugin(pluginManagement.getPlugins(), groupId, artifactId);
        if (managed != null
            && managed.getVersion() != null
            && !managed.getVersion().trim().isEmpty()) {
          return new Resolution(
              DependencyOrigin.DEPENDENCY_MANAGEMENT,
              gav(level),
              level == this.project,
              isPropertyVersion(managed.getVersion()));
        }
      }
      level = level.getParent();
    }
    return null;
  }

  /** Whether a raw, uninterpolated version string is a single {@code ${property}} placeholder. */
  private static boolean isPropertyVersion(final String version) {
    return version != null && SINGLE_PROPERTY.matcher(version.trim()).matches();
  }

  private static String interpolateWithProjectProperties(
      final MavenProject level, final String value) {
    if (value == null) {
      return null;
    }
    final Matcher matcher = SINGLE_PROPERTY.matcher(value.trim());
    if (matcher.matches() && level.getProperties() != null) {
      final String resolved = level.getProperties().getProperty(matcher.group(1));
      if (resolved != null) {
        return resolved;
      }
    }
    return value;
  }

  private static boolean isImport(final Dependency dependency) {
    return "import".equals(dependency.getScope()) && "pom".equals(dependency.getType());
  }

  private static Dependency find(
      final List<Dependency> dependencies, final String groupId, final String artifactId) {
    if (dependencies == null) {
      return null;
    }
    for (final Dependency dependency : dependencies) {
      if (dependency.getGroupId().equals(groupId)
          && dependency.getArtifactId().equals(artifactId)) {
        return dependency;
      }
    }
    return null;
  }

  private static Dependency findManaged(
      final List<Dependency> dependencies, final String groupId, final String artifactId) {
    if (dependencies == null) {
      return null;
    }
    for (final Dependency dependency : dependencies) {
      if (!isImport(dependency)
          && dependency.getGroupId().equals(groupId)
          && dependency.getArtifactId().equals(artifactId)) {
        return dependency;
      }
    }
    return null;
  }

  private static Plugin findPlugin(
      final List<Plugin> plugins, final String groupId, final String artifactId) {
    if (plugins == null) {
      return null;
    }
    for (final Plugin plugin : plugins) {
      if (effectiveGroupId(plugin).equals(groupId) && plugin.getArtifactId().equals(artifactId)) {
        return plugin;
      }
    }
    return null;
  }

  /**
   * A {@code <plugin>} without a {@code <groupId>} defaults to {@code org.apache.maven.plugins}.
   */
  private static String effectiveGroupId(final Plugin plugin) {
    return plugin.getGroupId() == null ? DEFAULT_PLUGIN_GROUP_ID : plugin.getGroupId();
  }

  private static String gav(final MavenProject project) {
    return project.getGroupId() + ":" + project.getArtifactId() + ":" + project.getVersion();
  }
}
