package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WrapperDetectorTest {

  @Test
  void usesTheWrapperWhenMvnwIsPresent(@TempDir final Path dir) throws IOException {
    Files.createFile(dir.resolve("mvnw"));

    assertThat(WrapperDetector.mvnCommand(dir.toString())).isEqualTo("./mvnw");
  }

  @Test
  void fallsBackToPlainMvnWhenMvnwIsMissing(@TempDir final Path dir) {
    assertThat(WrapperDetector.mvnCommand(dir.toString())).isEqualTo("mvn");
  }

  @Test
  void fallsBackToPlainMvnWhenDirectoryIsNull() {
    assertThat(WrapperDetector.mvnCommand(null)).isEqualTo("mvn");
  }
}
