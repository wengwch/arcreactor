package cn.veryai.arcreactor.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** An accepted asynchronous mutation, or an immediate no-op success when operationId is null. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InstanceMutationResult {
    private String operationId;
}
