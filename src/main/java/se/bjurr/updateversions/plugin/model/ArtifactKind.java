package se.bjurr.updateversions.plugin.model;

/**
 * Whether an {@link UpdateCandidate} is a project dependency or a build/plugin-management plugin.
 */
public enum ArtifactKind {
  DEPENDENCY,
  PLUGIN
}
