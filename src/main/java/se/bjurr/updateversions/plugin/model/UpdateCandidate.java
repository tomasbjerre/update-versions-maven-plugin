package se.bjurr.updateversions.plugin.model;

/** A dependency for which a newer version was found, plus where its version comes from. */
public class UpdateCandidate {
  private final String groupId;
  private final String artifactId;
  private final String currentVersion;
  private final String newestVersion;
  private final DependencyOrigin origin;
  private final boolean local;

  public UpdateCandidate(
      final String groupId,
      final String artifactId,
      final String currentVersion,
      final String newestVersion,
      final DependencyOrigin origin,
      final boolean local) {
    this.groupId = groupId;
    this.artifactId = artifactId;
    this.currentVersion = currentVersion;
    this.newestVersion = newestVersion;
    this.origin = origin;
    this.local = local;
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
}
