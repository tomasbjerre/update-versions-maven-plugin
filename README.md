# update-versions-maven-plugin

A Maven plugin that prints the dependencies that have newer versions available, split into what's
declared **directly in this module** and what comes **from the parent** (inherited dependency,
`<dependencyManagement>` entry, or imported BOM — each tagged accordingly), together with **one**
[`versions-maven-plugin`](https://www.mojohaus.org/versions/versions-maven-plugin/) command for
each of those two groups.

It is a companion to [`versions-maven-plugin`](https://www.mojohaus.org/versions/versions-maven-plugin/)
rather than a replacement: this plugin does not rewrite your `pom.xml` itself. It figures out
*where* each outdated dependency's version is controlled and tells you the right command to run
and where to run it, since that is not always the module you're standing in.

See also the Gradle equivalent, [`update-versions-gradle-plugin`](https://github.com/tomasbjerre/update-versions-gradle-plugin).

## Quick start

Bind the `show-updates` goal to a lifecycle phase so it prints automatically:

```xml
<plugin>
  <groupId>se.bjurr.updateversions</groupId>
  <artifactId>update-versions-maven-plugin</artifactId>
  <version>1.0.0</version>
  <executions>
    <execution>
      <goals>
        <goal>show-updates</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

With no `<phase>` given, it defaults to `verify`, so it prints at the end of `mvn verify` (and
therefore also `mvn install`/`mvn deploy`). If you want it at the end of `mvn package` instead,
bind it explicitly:

```xml
<execution>
  <phase>package</phase>
  <goals>
    <goal>show-updates</goal>
  </goals>
</execution>
```

Or run it directly, without binding it to anything:

```
mvn update-versions:show-updates
```

## Example output

Run against a module that has a direct dependency, a dependency inherited from its parent POM, a
dependency managed in the parent's `<dependencyManagement>`, and a dependency whose version comes
from a BOM imported by the parent:

```
[INFO] --- update-versions:1.0.0:show-updates (default) @ sample-child ---
[INFO]
📝 Dependencies can be updated!

Direct dependencies:

  📦 com.google.guava:guava 20.0 -> 33.8.0-jre

  Update with:

    mvn versions:use-latest-releases

From parent:

  📦 org.apache.commons:commons-lang3 3.1 -> 3.22.0 (inherited)
  📦 commons-io:commons-io 2.6 -> 2.22.0 (dependencyManagement)
  📦 com.fasterxml.jackson.core:jackson-databind 2.9.0 -> 2.23.0 (imported BOM)

  Update with:

    mvn versions:update-parent
```

That's real captured output from a sample project, not a mock-up — and only the very first line
actually carries Maven's `[INFO] ` prefix. The report is logged as a single `getLog().info(...)`
call with the whole block as one string, and Maven's own console logger only prefixes the first
line of a multi-line log message, not every line in it.

Each dependency under "From parent" is tagged with which kind of relationship it is —
`(inherited)` for a dependency declared directly in the parent's own `<dependencies>`,
`(dependencyManagement)` for one whose version comes from the parent's `<dependencyManagement>`,
`(imported BOM)` for one managed by a BOM the parent imports. A dependency with no tag is a plain
direct declaration. If a `dependencyManagement` entry or BOM import instead lives in *this*
module, it's tagged the same way but listed under "Direct dependencies" instead, since
`use-latest-releases` can fix it right here — see `ReportPrinterTest` for a worked example.

When everything is current:

```
[INFO] ✅ update-versions: all dependencies are up to date
```

## Why the grouping matters

Running `mvn versions:use-latest-releases -Dincludes=com.google.guava:guava` only works if that
dependency's version is actually declared, as a literal, in the module you run it from. If the
version instead comes from a parent POM, a `dependencyManagement` entry, or a BOM import, the same
command run in the wrong place is a silent no-op — nothing changes, no error either.

For anything not declared locally, the right move usually isn't to edit the dependency at all —
it's `mvn versions:update-parent`, which bumps the `<parent>` version itself. That only helps if a
newer release of the parent POM already contains the fix; if it doesn't, you'll need to update it
in the parent project's own source and cut a new release of it first.

## Parameters

| Property | Default | Description |
|---|---|---|
| `updateVersions.skip` | `false` | Skip the goal entirely. |
| `updateVersions.allowSnapshots` | `false` | Offer `-SNAPSHOT` versions as updates. |
| `updateVersions.ignoreDependenciesRegexp` | `` (empty) | Dependencies whose `groupId:artifactId:version` fully matches this regexp are left out of the report entirely. |

```xml
<configuration>
  <skip>false</skip>
  <allowSnapshots>false</allowSnapshots>
  <ignoreDependenciesRegexp>com\.example\.fixture:.*</ignoreDependenciesRegexp>
</configuration>
```

These three mirror the same-named features in
[`update-versions-gradle-plugin`](https://github.com/tomasbjerre/update-versions-gradle-plugin):

- **`ignoreDependenciesRegexp`** — ported as-is: a regexp matched in full against
  `groupId:artifactId:version`.
- **Only stable versions are offered.** A candidate version is only suggested if it contains one
  of the usual release keywords (`RELEASE`, `FINAL`, `GA`) or looks like a plain numeric version —
  so a `1.2.3` dependency is never bumped to a `2.0.0-alpha`/`-beta`/`-RC` release. This is always
  on, with no parameter to disable it, matching the Gradle plugin.
- **Skipped automatically in CI.** This goal is feedback for a developer running Maven locally,
  not something a CI pipeline needs — querying every dependency's version metadata on every build
  costs real time for no one to read. It's skipped, with a one-line log message instead, whenever
  any of the usual CI environment variables are set: `CI`, `GITHUB_ACTIONS`, `GITLAB_CI`,
  `TRAVIS`, `CIRCLECI`, `JENKINS_URL`, `TF_BUILD` (Azure Pipelines) or `BUILDKITE`. There's no
  parameter to turn this off, matching the Gradle plugin; use `-DupdateVersions.skip=true`/`=false`
  for a manual override if you ever need one.

## How it works

For every dependency actually in effect on the project (`MavenProject.getDependencies()`), the
plugin:

1. Walks this module's own `pom.xml`, then its parent, grandparent, and so on, comparing against
   each level's *original* (un-merged) model, to find which level first declares that
   `groupId:artifactId` — that's `DIRECT` (found in this module) or `PARENT` (found higher up).
2. If the declaration has no explicit version, it walks the same chain looking for a
   `<dependencyManagement>` entry, in Maven's own precedence order: a level's own direct entries
   before its imported BOMs, this module before its parent, and so on. A match in a plain
   `<dependencyManagement>` entry is `DEPENDENCY_MANAGEMENT`; a match found inside an imported BOM
   (resolved by fetching and parsing that BOM's own `pom.xml`, recursively through its own parent
   and import chain) is `BOM`.
3. Queries the repository for versions newer than the one in effect, the same way
   `versions-maven-plugin` does (via Maven Resolver's version-range resolution).
4. Splits the results into two groups by whether the controlling pom is this module (local) or an
   ancestor, tags each dependency with its origin, and renders **one command per group**:
   `mvn versions:use-latest-releases` for the local group, `mvn versions:update-parent` for the
   rest.

## Known limitations

- Maven profiles are not evaluated. A dependency or managed version only declared inside a
  `<profile>` is not seen.
- Property interpolation inside an *external* BOM's own `pom.xml` only resolves properties defined
  in that BOM's own `<properties>` or its ancestors' — not arbitrary expressions.
- When several BOMs manage the same artifact, the first one found while walking the declaration
  chain wins; this mirrors import order but does not re-implement Maven's full dependency
  management merge algorithm.
- Version ranges in dependency declarations aren't specially handled.

## Building this plugin

```
./mvnw install
```

`fmt-maven-plugin`, SpotBugs, PMD and Checkstyle run as part of the build (inherited from the
[`bjurr-maven-plugin-parent`](https://github.com/tomasbjerre/bjurr-maven) parent POM).
