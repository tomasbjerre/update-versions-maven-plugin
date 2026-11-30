package se.bjurr.updateversions.plugin.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class CiDetectorTest {

  @Test
  void isNotRunningInCiWithNoKnownEnvironmentVariables() {
    assertThat(CiDetector.isRunningInCi(Map.of())).isFalse();
  }

  @Test
  void detectsGitHubActions() {
    assertThat(CiDetector.isRunningInCi(Map.of("GITHUB_ACTIONS", "true"))).isTrue();
  }

  @Test
  void detectsJenkinsByUrlPresenceAlone() {
    assertThat(CiDetector.isRunningInCi(Map.of("JENKINS_URL", "https://jenkins.example.com")))
        .isTrue();
  }

  @Test
  void aFalseCiVariableIsNotRunningInCi() {
    assertThat(CiDetector.isRunningInCi(Map.of("CI", "false"))).isFalse();
  }
}
