package se.bjurr.updateversions.plugin.internal;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.DependencyManagement;
import org.apache.maven.model.Model;
import org.apache.maven.model.Parent;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves a BOM (or any other imported pom) and reads the versions it manages, following its own
 * parent and {@code <scope>import</scope>} chain a bounded number of levels so that properties used
 * inside the BOM itself can be interpolated.
 *
 * <p>This is a best-effort reader: it does not evaluate profiles, and property interpolation only
 * covers the BOM's own {@code <properties>} and those of its ancestors, not arbitrary expressions.
 */
public class BomReader {
  private static final Logger LOG = LoggerFactory.getLogger(BomReader.class);
  private static final int MAX_DEPTH = 6;

  private final RepositorySystem repositorySystem;
  private final RepositorySystemSession session;
  private final java.util.List<RemoteRepository> remoteRepositories;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "RepositorySystem/RepositorySystemSession are Maven-managed components, not copyable value objects")
  public BomReader(
      final RepositorySystem repositorySystem,
      final RepositorySystemSession session,
      final java.util.List<RemoteRepository> remoteRepositories) {
    this.repositorySystem = repositorySystem;
    this.session = session;
    this.remoteRepositories = new ArrayList<>(remoteRepositories);
  }

  /** Reads the {@code groupId:artifactId -> version} entries managed by the given BOM. */
  public Map<String, String> readManagedVersions(
      final String groupId, final String artifactId, final String version) {
    final Map<String, String> managed = new HashMap<>();
    this.readInto(managed, groupId, artifactId, version, new HashSet<>(), 0);
    return managed;
  }

  private void readInto(
      final Map<String, String> managed,
      final String groupId,
      final String artifactId,
      final String version,
      final Set<String> visited,
      final int depth) {
    if (version == null || depth > MAX_DEPTH) {
      return;
    }
    final String key = groupId + ":" + artifactId + ":" + version;
    if (!visited.add(key)) {
      return;
    }
    final Model model = this.resolveModel(groupId, artifactId, version);
    if (model == null) {
      return;
    }
    final Map<String, String> properties = this.collectProperties(model, depth);
    final DependencyManagement dependencyManagement = model.getDependencyManagement();
    if (dependencyManagement != null) {
      for (final Dependency dependency : dependencyManagement.getDependencies()) {
        final String ga = dependency.getGroupId() + ":" + dependency.getArtifactId();
        final String resolvedVersion = this.interpolate(dependency.getVersion(), properties);
        if ("import".equals(dependency.getScope()) && "pom".equals(dependency.getType())) {
          this.readInto(
              managed,
              this.interpolate(dependency.getGroupId(), properties),
              this.interpolate(dependency.getArtifactId(), properties),
              resolvedVersion,
              visited,
              depth + 1);
        } else if (resolvedVersion != null && !managed.containsKey(ga)) {
          managed.put(ga, resolvedVersion);
        }
      }
    }
    final Parent parent = model.getParent();
    if (parent != null) {
      this.readInto(
          managed,
          parent.getGroupId(),
          parent.getArtifactId(),
          parent.getVersion(),
          visited,
          depth + 1);
    }
  }

  private Map<String, String> collectProperties(final Model model, final int depth) {
    final Map<String, String> properties = new HashMap<>();
    if (model.getParent() != null && depth < MAX_DEPTH) {
      final Parent parent = model.getParent();
      final Model parentModel =
          this.resolveModel(parent.getGroupId(), parent.getArtifactId(), parent.getVersion());
      if (parentModel != null) {
        properties.putAll(this.collectProperties(parentModel, depth + 1));
      }
    }
    if (model.getProperties() != null) {
      for (final Map.Entry<Object, Object> entry : model.getProperties().entrySet()) {
        properties.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
      }
    }
    if (model.getVersion() != null) {
      properties.put("project.version", model.getVersion());
    }
    return properties;
  }

  private Model resolveModel(final String groupId, final String artifactId, final String version) {
    if (groupId == null || artifactId == null || version == null) {
      return null;
    }
    try {
      final Artifact pomArtifact = new DefaultArtifact(groupId, artifactId, "pom", version);
      final ArtifactRequest request =
          new ArtifactRequest(pomArtifact, this.remoteRepositories, null);
      final ArtifactResult result = this.repositorySystem.resolveArtifact(this.session, request);
      final File file = result.getArtifact().getFile();
      try (InputStream in = new FileInputStream(file)) {
        return new MavenXpp3Reader().read(in);
      }
    } catch (final Exception e) {
      LOG.debug(
          "update-versions: could not read pom for " + groupId + ":" + artifactId + ":" + version,
          e);
      return null;
    }
  }

  private String interpolate(final String value, final Map<String, String> properties) {
    if (value == null) {
      return null;
    }
    String result = value;
    for (int i = 0; i < 5 && result.contains("${"); i++) {
      boolean changed = false;
      for (final Map.Entry<String, String> entry : properties.entrySet()) {
        final String placeholder = "${" + entry.getKey() + "}";
        if (entry.getValue() != null && result.contains(placeholder)) {
          result = result.replace(placeholder, entry.getValue());
          changed = true;
        }
      }
      if (!changed) {
        break;
      }
    }
    return result;
  }
}
