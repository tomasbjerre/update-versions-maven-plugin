package se.bjurr.updateversions.plugin.model;

/** Where a dependency, or the version it resolves to, is declared. */
public enum DependencyOrigin {
  /** Declared with an explicit version in this module's own {@code pom.xml}. */
  DIRECT,
  /** Declared in an ancestor POM's {@code <dependencies>} and inherited by this module. */
  PARENT,
  /** Version comes from a {@code <dependencyManagement>} entry, not an imported BOM. */
  DEPENDENCY_MANAGEMENT,
  /** Version comes from a {@code <dependencyManagement>} entry imported from a BOM. */
  BOM
}
