package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.user.reply.UserCleanupReply;
import java.io.Serial;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Public progress of the user's resource cleanup. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserCleanupView implements Serializable {
    @Serial
    private static final long serialVersionUID = 0L;

    private String userId;
    private String phase;
    private String currentResourceId;
    private int remainingNetworks;
    private int remainingShares;
    private int remainingProjects;
    private String failureMessage;

    public static UserCleanupView from(UserCleanupReply reply) {
        var cleanup = reply.cleanup();
        return new UserCleanupView(reply.userId(), cleanup == null ? "IDLE" : cleanup.phase().name(),
                reply.currentResourceId(), reply.remainingNetworks(), reply.remainingShares(), reply.remainingProjects(),
                cleanup == null ? null : cleanup.failureMessage());
    }
}
