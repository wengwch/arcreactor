package cn.veryai.arcreactor.web.params;

import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam.BandwidthLimitParam;
import jakarta.validation.Valid;
import lombok.Data;

/** Direct QoS execution targets without a business expiration or history record. */
@Data
public class InternalUpdateInstanceQosParam {
    @Valid
    private BandwidthLimitParam parentPort;
    @Valid
    private BandwidthLimitParam subPort;
}
