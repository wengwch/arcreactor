package cn.veryai.arcreactor.service;

import cn.veryai.arcreactor.actor.user.UserResources;
import cn.veryai.arcreactor.actor.user.reply.UserCleanupReply;
import cn.veryai.arcreactor.exceptions.BaseException;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.mapper.UserCleanupViewMapper;
import cn.veryai.arcreactor.vo.UserCleanupView;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserCleanupService {
    private final UserResources userResources;
    private final UserCleanupViewMapper cleanupViewMapper;

    public CompletionStage<UserCleanupView> cleanup(String userId) {
        requireUserId(userId);
        try {
            return userResources.cleanup(userId).handle((reply, error) -> {
                if (error != null) throw operationFailure(error);
                if (reply == null || reply.status() == null || !userId.equals(reply.userId())) {
                    throw new BaseException(ErrorCode.BAD_GATEWAY);
                }
                if (reply.status() == UserCleanupReply.Status.REJECTED) {
                    throw new BaseException(ErrorCode.CONFLICT);
                }
                return UserCleanupView.from(reply);
            });
        } catch (RuntimeException exception) {
            throw operationFailure(exception);
        }
    }

    @Transactional(readOnly = true)
    public UserCleanupView getCleanup(String userId) {
        requireUserId(userId);
        return cleanupViewMapper.findByUser(userId);
    }

    private static void requireUserId(String userId) {
        if (userId == null || userId.isBlank() || userId.length() > 255) {
            throw new BaseException(ErrorCode.BAD_REQUEST);
        }
    }

    private static BaseException operationFailure(Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof BaseException business) return business;
        return new BaseException(cause instanceof TimeoutException
                ? ErrorCode.GATEWAY_TIMEOUT : ErrorCode.BAD_GATEWAY, cause);
    }
}
