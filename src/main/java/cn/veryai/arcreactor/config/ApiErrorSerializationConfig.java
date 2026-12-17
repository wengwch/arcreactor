package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import cn.veryai.arcreactor.i18n.ErrorCode;
import cn.veryai.arcreactor.i18n.ErrorCode.Scope;
import cn.veryai.arcreactor.i18n.MessageService;
import cn.veryai.arcreactor.vo.InstanceView;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.OrderView;
import cn.veryai.arcreactor.vo.PortForwardingView;
import cn.veryai.arcreactor.vo.ShareView;
import cn.veryai.arcreactor.vo.UserCleanupView;
import java.util.function.Supplier;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.ser.std.StdSerializer;

/** Hides diagnostic errors in HTTP JSON without changing persisted workflow state. */
@Configuration(proxyBeanMethods = false)
public class ApiErrorSerializationConfig {

    @Bean
    JsonMapperBuilderCustomizer apiErrorSerializationCustomizer() {
        return builder -> builder
                .addMixIn(InstanceView.class, InstanceErrorMixin.class)
                .addMixIn(InstanceViewEntity.class, InstanceErrorMixin.class)
                .addMixIn(PortForwardingView.class, FailureMessageMixin.class)
                .addMixIn(PortForwardingEntity.class, FailureMessageMixin.class)
                .addMixIn(ShareView.class, FailureMessageMixin.class)
                .addMixIn(UserCleanupView.class, FailureMessageMixin.class)
                .addMixIn(LeaseView.class, BusinessErrorMixin.class)
                .addMixIn(LeaseView.Mutation.class, BusinessErrorMixin.class)
                .addMixIn(OrderView.class, BusinessErrorMixin.class);
    }

    abstract static class FailureMessageMixin {
        @JsonSerialize(using = ErrorMessageSerializer.class)
        public abstract String getFailureMessage();
    }

    abstract static class InstanceErrorMixin {
        @JsonSerialize(using = ErrorMessageSerializer.class)
        public abstract String getFailureMessage();

        @JsonSerialize(using = InstanceFailureCodeSerializer.class)
        public abstract String getFailureCode();
    }

    abstract static class BusinessErrorMixin {
        @JsonSerialize(using = BusinessErrorSerializer.class)
        public abstract String getError();
    }

    public abstract static class ErrorCodeSerializer extends StdSerializer<String> {
        private final Scope scope;
        private final Supplier<String> fallback;

        protected ErrorCodeSerializer(Scope scope, Supplier<String> fallback) {
            super(String.class);
            this.scope = scope;
            this.fallback = fallback;
        }

        @Override
        public void serialize(String value, JsonGenerator generator, SerializationContext context) {
            generator.writeString(scope.canExpose(value) ? value : fallback.get());
        }
    }

    public static final class ErrorMessageSerializer extends ErrorCodeSerializer {
        public ErrorMessageSerializer(MessageService messageService) {
            super(Scope.INTERNAL, () -> messageService.getMessage("error.operation.failed"));
        }
    }

    public static final class BusinessErrorSerializer extends ErrorCodeSerializer {
        public BusinessErrorSerializer(MessageService messageService) {
            super(Scope.BUSINESS, () -> messageService.getMessage("error.operation.failed"));
        }
    }

    public static final class InstanceFailureCodeSerializer extends ErrorCodeSerializer {
        public InstanceFailureCodeSerializer() {
            super(Scope.INSTANCE_FAILURE, ErrorCode.INSTANCE_OPERATION_FAILED::name);
        }
    }
}
