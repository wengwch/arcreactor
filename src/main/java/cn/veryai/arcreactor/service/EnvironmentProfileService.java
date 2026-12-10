package cn.veryai.arcreactor.service;

import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

/** Runtime profile checks shared by business logic and configuration. */
@Service
@RequiredArgsConstructor
public class EnvironmentProfileService {
  private final Environment environment;

  /** Production detection only considers explicitly active profiles, ignoring case. */
  public boolean isProdProfile() {
    return Arrays.stream(environment.getActiveProfiles()).anyMatch("prod"::equalsIgnoreCase);
  }

  /** Uses Spring matching, including default profiles when none are active. */
  public boolean isLocalProfile() {
    return environment.matchesProfiles("local");
  }
}
