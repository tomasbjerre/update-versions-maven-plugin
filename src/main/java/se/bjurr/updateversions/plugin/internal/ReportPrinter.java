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
 * each one is, with the exact command(s) that will actually apply the updates in each group rather
 * than one blanket suggestion per dependency or plugin.
 *
 * <p>{@code versions:use-latest-releases} silently skips any dependency or plugin whose version is
 * a {@code ${property}} placeholder (it would risk changing a property used elsewhere too), and it
 * skips plugins altogether unless {@code -DprocessPlugins=true} is passed. So the command that is
 * actually effective depends on how each item's version is declared; this picks the narrowest set
 * of commands that covers everything in a group.
 */
public class ReportPrinter {
  private static final String UP_TO_DATE =
      "✅ update-versions: all dependencies and plugins are up to date";
  private static final String USE_LATEST_RELEASES = "versions:use-latest-releases";
  private static final String USE_LATEST_RELEASES_WITH_PLUGINS =
      "versions:use-latest-releases -DprocessPlugins=true";
  private static final String UPDATE_PROPERTIES = "versions:update-properties";
  private static final String UPDATE_PARENT = "versions:update-parent";

  /** Same as {@link #render(List, String)}, suggesting a plain {@code mvn} invocation. */
  public String render(final List<UpdateCandidate> candidates) {
    return this.render(candidates, "mvn");
  }

  /**
   * @param mvnCommand how to invoke Maven in the suggested commands, e.g. {@code "mvn"} or {@code
   *     "./mvnw"} (see {@link WrapperDetector}).
   */
  public String render(final List<UpdateCandidate> candidates, final String mvnCommand) {
    if (candidates.isEmpty()) {
      return UP_TO_DATE;
    }
    final StringBuilder sb = new StringBuilder("\n📝 Dependencies and plugins can be updated!");
    final List<UpdateCandidate> direct =
        select(
            candidates,
            true,
            DependencyOrigin.DIRECT,
            DependencyOrigin.PARENT,
            DependencyOrigin.DEPENDENCY_MANAGEMENT,
            DependencyOrigin.BOM);
    this.appendGroup(sb, "Direct", direct, commandsFor(direct, mvnCommand));
    final List<UpdateCandidate> fromParent =
        select(
            candidates,
            false,
            DependencyOrigin.PARENT,
            DependencyOrigin.DEPENDENCY_MANAGEMENT,
            DependencyOrigin.BOM);
    this.appendGroup(sb, "From parent", fromParent, List.of(mvnCommand + " " + UPDATE_PARENT));
    return sb.toString();
  }

  /**
   * The narrowest set of commands that will actually update every item in {@code items}: {@code
   * update-properties} for anything version-pinned through a property, plus whichever flavour of
   * {@code use-latest-releases} covers the rest (the plugin-enabled one if any literal-version
   * plugin is present, since that also covers literal-version dependencies).
   */
  private static List<String> commandsFor(
      final List<UpdateCandidate> items, final String mvnCommand) {
    final boolean hasPropertyVersion = items.stream().anyMatch(UpdateCandidate::isVersionProperty);
    final boolean hasLiteralPlugin =
        items.stream().anyMatch(c -> !c.isVersionProperty() && c.getKind() == ArtifactKind.PLUGIN);
    final boolean hasLiteralDependency =
        items.stream()
            .anyMatch(c -> !c.isVersionProperty() && c.getKind() == ArtifactKind.DEPENDENCY);

    final List<String> commands = new ArrayList<>();
    if (hasLiteralPlugin) {
      commands.add(USE_LATEST_RELEASES_WITH_PLUGINS);
    } else if (hasLiteralDependency) {
      commands.add(USE_LATEST_RELEASES);
    }
    if (hasPropertyVersion) {
      commands.add(UPDATE_PROPERTIES);
    }
    final List<String> fullCommands = new ArrayList<>();
    for (final String command : commands) {
      fullCommands.add(mvnCommand + " " + command);
    }
    return fullCommands;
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
      final List<String> commands) {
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
    sb.append("\n  Update with:\n\n    ");
    for (int i = 0; i < commands.size(); i++) {
      if (i > 0) {
        sb.append(" \\\n      && ");
      }
      sb.append(commands.get(i));
    }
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
