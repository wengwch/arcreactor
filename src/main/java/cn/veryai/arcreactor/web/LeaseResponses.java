package cn.veryai.arcreactor.web;

import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.RespWrapper;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

public final class LeaseResponses {
    private LeaseResponses() {}

    public static ResponseEntity<RespWrapper<LeaseView.Mutation, Object>> mutation(LeaseView.Mutation result) {
        HttpStatus status = result.isAccepted() ? HttpStatus.ACCEPTED : HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(RespWrapper.success(result));
    }
}
