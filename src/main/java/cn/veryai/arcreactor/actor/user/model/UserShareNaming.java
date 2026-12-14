package cn.veryai.arcreactor.actor.user.model;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Shared naming rules for Manila requests, projections and instance mount credentials. */
public final class UserShareNaming {
  private UserShareNaming() {}

  public static String name(String userId, ShareKind kind, String shareId) {
    return kind == ShareKind.SYSTEM
        ? "veryai:sys:" + userShareToken(userId, shareId)
        : "veryai:user:" + userShareToken(userId, shareId);
  }

  public static String description(String userId, ShareKind kind, String shareId) {
    return kind == ShareKind.SYSTEM
            ? "veryai:sys:" + userShareToken(userId, shareId)
            : "veryai:user:" + userShareToken(userId, shareId);
  }

  public static String accessTo(String userId, String regionId) {
    // The length prefix keeps the pair unambiguous even when either ID contains a colon.
    String identity = userId.length() + ":" + userId + regionId;
    return "veryai_" + UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
  }

  private static String userShareToken(String userId, String shareId) {
    // Keep remote names bounded and distinguish user/ID boundaries without truncating either ID.
    String identity = userId + ":" + shareId;
    return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
  }

}
