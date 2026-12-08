package cn.veryai.arcreactor.vo;

import cn.veryai.arcreactor.actor.user.model.ShareKind;
import cn.veryai.arcreactor.actor.user.model.UserShareState;
import java.io.Serial;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.openstack4j.model.manila.Share;

/** Public share status, without Manila access credentials. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ShareView implements Serializable {
    @Serial
    private static final long serialVersionUID = 0L;

    private String shareId;
    private String userId;
    private String regionId;
    private ShareKind kind;
    private String phase;
    private int size;
    private Share.Protocol shareProto;
    private String shareType;
    private String osShareId;
    private String exportLocationPath;
    private String failureMessage;

    public static ShareView from(String userId, UserShareState share) {
        return new ShareView(share.shareId(), userId, share.regionId(), share.spec().kind(),
                share.phase().name(), share.spec().size(), share.spec().shareProto(), share.spec().shareType(),
                share.osShareId(), share.exportLocationPath(), share.failureMessage());
    }
}
