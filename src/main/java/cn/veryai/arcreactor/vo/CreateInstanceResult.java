package cn.veryai.arcreactor.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The workflow has been accepted; provisioning continues asynchronously. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateInstanceResult {
    private String instanceId;
    private String requestId;
    private String username;
    private String password;
    private String jupyterToken;

    @Override
    public String toString() {
        return "CreateInstanceResult[instanceId=" + instanceId + ", requestId=" + requestId
                + ", username=" + username + ", password=<redacted>, jupyterToken=<redacted>]";
    }
}
