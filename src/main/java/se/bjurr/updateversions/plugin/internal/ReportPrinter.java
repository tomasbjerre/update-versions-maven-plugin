package se.bjurr.updateversions.plugin.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import se.bjurr.updateversions.plugin.model.ArtifactKind;
import se.bjurr.updateversions.plugin.model.DependencyOrigin;
import se.bjurr.updateversions.plugin.model.UpdateCandidate;

/**
 * Renders {@link UpdateCandidate}s as a single block of text: what's declared directly in this
 * module versus everything that comes from a parent POM, tagged with which kind of relationship
 * each one is, with one update command per group rather than one per dependency or plugin.
 */
public class ReportPrinter {
  private static final String UP_TO_DATE =
      "✅ update-versions: all dependencies and plugins are up to date";

  public String render(final List<UpdateCandidate> candidates) {
    if (candidates.isEmpty()) {
      return UP_TO_DATE;
    }
    final StringBuilder sb = new StringBuilder("\n📝 Dependencies and plugins can be updated!");
    this.appendGroup(
        sb,
        "Direct",
        select(
            candidates,
            true,
            DependencyOrigin.DIRECT,
            DependencyOrigin.PARENT,
            DependencyOrigin.DEPENDENCY_MANAGEMENT,
            DependencyOrigin.BOM),
        "mvn versions:use-latest-releases");
    this.appendGroup(
        sb,
        "From parent",
        select(
            candidates,
            false,
            DependencyOrigin.PARENT,
            DependencyOrigin.DEPENDENCY_MANAGEMENT,
            DependencyOrigin.BOM),
        "mvn versions:update-parent");
    return sb.toString();
  }

  private static List<UpdateCandidate> select(
      final List<UpdateCandidate> all, final boolean local, final DependencyOrigin... inOrder) {
    final List<UpdateCandidate> result = new ArrayList<>();
    for (final DependencyOrigin origin : inOrder) {
      all.stream()
          .filter(c -> c.getOrigin() == origin && c.isLocal() == local)
          .sorted(Comparator.comparing(UpdateCandidate::getGa))
          .forEach(result::add);
    }
    return result;
  }

  private void appendGroup(
      final StringBuilder sb,
      final String title,
      final List<UpdateCandidate> items,
      final String command) {
    if (items.isEmpty()) {
      return;
    }
    sb.append("\n\n").append(title).append(":\n\n");
    for (final UpdateCandidate item : items) {
      sb.append("  📦 ")
          .append(item.getGa())
          .append(' ')
          .append(item.getCurrentVersion())
          .append(" -> ")
          .append(item.getNewestVersion())
          .append(suffix(item.getOrigin(), item.getKind()))
          .append('\n');
    }
    sb.append("\n  Update with:\n\n    ").append(command);
  }

  private static String suffix(final DependencyOrigin origin, final ArtifactKind kind) {
    final boolean isPlugin = kind == ArtifactKind.PLUGIN;
    switch (origin) {
      case PARENT:
        return " (inherited)";
      case DEPENDENCY_MANAGEMENT:
        return isPlugin ? " (pluginManagement)" : " (dependencyManagement)";
      case BOM:
        return " (imported BOM)";
      default:
        return isPlugin ? " (plugin)" : "";
    }
  }
}
