package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.entity.InstanceViewEntity;
import cn.veryai.arcreactor.entity.PortForwardingEntity;
import cn.veryai.arcreactor.i18n.MessageService;
import cn.veryai.arcreactor.vo.InstanceView;
import cn.veryai.arcreactor.vo.LeaseView;
import cn.veryai.arcreactor.vo.OrderView;
import cn.veryai.arcreactor.vo.PortForwardingView;
import cn.veryai.arcreactor.vo.ShareView;
import cn.veryai.arcreactor.vo.UserCleanupView;
import java.util.Set;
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

    public static class ErrorMessageSerializer extends StdSerializer<String> {
        private final MessageService messageService;

        public ErrorMessageSerializer(MessageService messageService) {
            super(String.class);
            this.messageService = messageService;
        }

        @Override
        public void serialize(String value, JsonGenerator generator, SerializationContext context) {
            // Jackson handles null values itself. Empty values still mean there is no error.
            generator.writeString(value.isBlank() ? value : messageService.getMessage("error.operation.failed"));
        }
    }

    public static final class BusinessErrorSerializer extends ErrorMessageSerializer {
        // Only established business outcomes may pass through; exception text is never a code.
        private static final Set<String> PUBLIC_CODES = Set.of(
                "INSUFFICIENT_FUNDS", "REQUEST_CONFLICT", "CURRENT_PERIOD_NOT_ENDED",
                "LEASE_NOT_RENEWABLE", "LEASE_SUSPENDED", "LEASE_NOT_SUSPENDED",
                "LEASE_BUSY", "LEASE_NOT_FOUND", "ORDER_PENDING", "RESUME_SUPERSEDED",
                "INSTANCE_NOT_ACTIVE", "INSTANCE_UNAVAILABLE", "INSTANCE_FAILED",
                "TRIAL_VOUCHER_REJECTED", "TRIAL_VOUCHER_NOT_FOUND", "TRIAL_VOUCHER_USER_MISMATCH",
                "TRIAL_VOUCHER_GPU_TYPE_MISMATCH", "TRIAL_VOUCHER_HOURS_INVALID",
                "TRIAL_VOUCHER_EXPIRED", "TRIAL_VOUCHER_UNAVAILABLE", "TRIAL_VOUCHER_ALREADY_LOCKED",
                "TRIAL_VOUCHER_ALREADY_USED", "TRIAL_VOUCHER_BINDING_CONFLICT",
                "TRIAL_VOUCHER_NOT_LOCKED", "TRIAL_VOUCHER_EXPIRY_INVALID",
                "TRIAL_VOUCHER_DISABLE_CONFLICT", "TRIAL_VOUCHER_INVALID_REQUEST");

        public BusinessErrorSerializer(MessageService messageService) {
            super(messageService);
        }

        @Override
        public void serialize(String value, JsonGenerator generator, SerializationContext context) {
            if (PUBLIC_CODES.contains(value)) {
                generator.writeString(value);
            } else {
                super.serialize(value, generator, context);
            }
        }
    }

    public static final class InstanceFailureCodeSerializer extends StdSerializer<String> {
        public InstanceFailureCodeSerializer() {
            super(String.class);
        }

        @Override
        public void serialize(String value, JsonGenerator generator, SerializationContext context) {
            if (value.isBlank()) {
                generator.writeString(value);
                return;
            }
            // Map a closed set of internal outcomes instead of exposing arbitrary stored strings.
            String publicCode = switch (value) {
                case "NOVA_CREATE_REJECTED" -> "INSTANCE_CREATE_REJECTED";
                case "NOVA_CREATE_FAILED", "NOVA_ERROR" -> "INSTANCE_CREATE_FAILED";
                case "NOVA_QUERY_FAILED" -> "INSTANCE_STATUS_QUERY_FAILED";
                case "NOVA_CREATION_UNCONFIRMED" -> "INSTANCE_CREATE_UNCONFIRMED";
                case "NOVA_SERVER_MISSING" -> "INSTANCE_NOT_FOUND";
                case "NOVA_REBOOT_UNCONFIRMED" -> "INSTANCE_REBOOT_UNCONFIRMED";
                case "NOVA_REBUILD_UNCONFIRMED" -> "INSTANCE_REBUILD_UNCONFIRMED";
                case "NOVA_REBOOT_REJECTED", "NOVA_REBOOT_CHECK_FAILED", "NOVA_REBOOT_SERVER_MISSING",
                        "NOVA_REBOOT_RESULT_INVALID", "NOVA_REBOOT_NOVA_ERROR", "NOVA_REBOOT_IMAGE_MISMATCH" ->
                        "INSTANCE_REBOOT_FAILED";
                case "NOVA_REBUILD_REJECTED", "NOVA_REBUILD_CHECK_FAILED", "NOVA_REBUILD_SERVER_MISSING",
                        "NOVA_REBUILD_RESULT_INVALID", "NOVA_REBUILD_NOVA_ERROR", "NOVA_REBUILD_IMAGE_MISMATCH" ->
                        "INSTANCE_REBUILD_FAILED";
                case "DEPENDENCY_PREPARATION_FAILED", "SECURITY_GROUP_PREPARATION_FAILED",
                        "11712", "11713", "11714", "11715", "11717" -> "INSTANCE_PREPARATION_FAILED";
                case "SECURITY_GROUP_RULE_FAILED" -> "FORWARDING_PREPARATION_FAILED";
                case "SCHEDULING_FAILED", "NO_VALID_HOST", "RESERVATION_REJECTED",
                        "RESERVATION_RETRY_EXHAUSTED", "RESERVATION_CONFIRM_REJECTED",
                        "RESERVATION_CONFIRM_RETRY_EXHAUSTED" -> "INSTANCE_RESOURCE_UNAVAILABLE";
                case "PROVISIONING_POLL_EXHAUSTED" -> "INSTANCE_CREATE_TIMEOUT";
                case "DELETION_POLL_EXHAUSTED" -> "INSTANCE_DELETE_TIMEOUT";
                case "NETWORK_PREPARATION_FAILED", "FORWARDING_PREPARATION_FAILED",
                        "FORWARDING_RESULT_INVALID", "FORWARDING_DELETE_FAILED", "SSH_CHECK_FAILED" -> value;
                default -> "INSTANCE_OPERATION_FAILED";
            };
            generator.writeString(publicCode);
        }
    }
}
