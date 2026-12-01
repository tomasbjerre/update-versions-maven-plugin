package se.bjurr.updateversions.plugin.model;

/**
 * A dependency or plugin for which a newer version was found, plus where its version comes from.
 */
public class UpdateCandidate {
  private final String groupId;
  private final String artifactId;
  private final String currentVersion;
  private final String newestVersion;
  private final DependencyOrigin origin;
  private final boolean local;
  private final ArtifactKind kind;
  private final boolean versionIsProperty;

  public UpdateCandidate(
      final String groupId,
      final String artifactId,
      final String currentVersion,
      final String newestVersion,
      final DependencyOrigin origin,
      final boolean local,
      final ArtifactKind kind) {
    this(groupId, artifactId, currentVersion, newestVersion, origin, local, kind, false);
  }

  public UpdateCandidate(
      final String groupId,
      final String artifactId,
      final String currentVersion,
      final String newestVersion,
      final DependencyOrigin origin,
      final boolean local,
      final ArtifactKind kind,
      final boolean versionIsProperty) {
    this.groupId = groupId;
    this.artifactId = artifactId;
    this.currentVersion = currentVersion;
    this.newestVersion = newestVersion;
    this.origin = origin;
    this.local = local;
    this.kind = kind;
    this.versionIsProperty = versionIsProperty;
  }

  public String getGa() {
    return this.groupId + ":" + this.artifactId;
  }

  public String getCurrentVersion() {
    return this.currentVersion;
  }

  public String getNewestVersion() {
    return this.newestVersion;
  }

  public DependencyOrigin getOrigin() {
    return this.origin;
  }

  /** Whether the pom controlling this version is this module's own, as opposed to an ancestor. */
  public boolean isLocal() {
    return this.local;
  }

  /** Whether this is a project dependency or a build/plugin-management plugin. */
  public ArtifactKind getKind() {
    return this.kind;
  }

  /**
   * Whether the version controlling this dependency/plugin is a {@code ${property}} placeholder
   * rather than a literal version string. {@code versions:use-latest-releases} and {@code
   * versions:use-next-releases} skip these; they need {@code versions:update-properties} instead.
   */
  public boolean isVersionProperty() {
    return this.versionIsProperty;
  }
}
