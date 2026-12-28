# update-versions-maven-plugin

[![Maven Central](https://img.shields.io/maven-central/v/se.bjurr.updateversions/update-versions-maven-plugin.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/se.bjurr.updateversions/update-versions-maven-plugin)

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

Declare the plugin with `<extensions>true</extensions>` to have the report printed as the very
last thing in the build, after `BUILD SUCCESS`, whatever you run: `mvn package`, `mvn verify`,
`mvn install`, ...

```xml
<plugin>
  <groupId>se.bjurr.updateversions</groupId>
  <artifactId>update-versions-maven-plugin</artifactId>
  <version>x</version>
  <extensions>true</extensions>
</plugin>
```

In a multi-module build, all modules are merged into one report.

The lookups for newer versions start as soon as Maven has read the projects and run in the
background, several at a time, while the build itself runs. A dependency shared by several modules
is looked up only once. So by the time the build is done, the report is usually ready to print.

The report is not printed, and nothing is looked up, when:

- the build failed,
- only the `clean` lifecycle (`mvn clean`), or only plugin goals (`mvn dependency:tree`), were run,
- Maven runs quiet (`mvn -q`),
- running in CI,
- `skip` is set (`-DupdateVersions.skip=true` or `<configuration><skip>true</skip></configuration>`).

Parameters are read from the plugin's `<configuration>`, then from `-DupdateVersions.<parameter>`,
then from a project property of that name.

### As a goal

You can also bind the `show-updates` goal to a lifecycle phase instead:

```xml
<plugin>
  <groupId>se.bjurr.updateversions</groupId>
  <artifactId>update-versions-maven-plugin</artifactId>
  <version>x</version>
  <executions>
    <execution>
      <goals>
        <goal>show-updates</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

With no `<phase>` given, it defaults to `verify`, so it prints at the end of that module's
`mvn verify` (and therefore also `mvn install`/`mvn deploy`), one report per module. If you want it
in `mvn package` instead, bind it explicitly:

```xml
<execution>
  <phase>package</phase>
  <goals>
    <goal>show-updates</goal>
  </goals>
</execution>
```

If the plugin is also declared with `<extensions>true</extensions>`, a bound goal stays quiet and
leaves the report to the end of the build, so it is never printed twice.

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

When everything is current:

```
[INFO] ✅ update-versions: all dependencies are up to date
```

## Only updating to stable versions

The report only lists stable versions, but the suggested `mvn versions:use-latest-releases` only
skips SNAPSHOTs. Maven treats versions like `2.0.0-beta1`, `3.1-RC2` or `5.0-M1` as releases, so
the command may pick one of those. To have `versions-maven-plugin` (2.13.0+) ignore them, give it
one or more regexes of versions to ignore.

On the command line:

```bash
mvn versions:use-latest-releases \
  -Dmaven.version.ignore='(?i).*[.-](alpha|beta|rc|cr|m|milestone|preview|ea)[.-]?\d*([.-].*)?'
```

Or permanently, in the `pom.xml`:

```xml
<plugin>
  <groupId>org.codehaus.mojo</groupId>
  <artifactId>versions-maven-plugin</artifactId>
  <version>x</version>
  <configuration>
    <ruleSet>
      <ignoreVersions>
        <ignoreVersion>
          <type>regex</type>
          <version>(?i).*[.-](alpha|beta|rc|cr|m|milestone|preview|ea)[.-]?\d*([.-].*)?</version>
        </ignoreVersion>
      </ignoreVersions>
    </ruleSet>
  </configuration>
</plugin>
```

## Excluding artifacts

Set the `excludes` property, which `versions-maven-plugin` also reads, to hide artifacts from the
report and keep them from being updated:

```xml
<properties>
  <excludes>org.openapitools:openapi-generator</excludes>
</properties>
```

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
