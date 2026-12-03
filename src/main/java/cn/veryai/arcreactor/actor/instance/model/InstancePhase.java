package cn.veryai.arcreactor.actor.instance.model;

import cn.veryai.arcreactor.enums.VMStatus;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum InstancePhase {
    NEW(VMStatus.INIT),
    SCHEDULING(VMStatus.INIT),
    RESERVING_RESOURCES(VMStatus.INIT),
    PREPARING_DEPENDENCIES(VMStatus.INIT),
    PREPARING_SECURITY_GROUP(VMStatus.INIT),
    PREPARING_NETWORK(VMStatus.INIT),
    PREPARING_FORWARDING(VMStatus.INIT),
    PROVISIONING(VMStatus.INIT),
    CONFIRMING(VMStatus.INIT),
    ACTIVE(VMStatus.ACTIVE),
    REBOOTING(VMStatus.REBOOT),
    REBUILDING(VMStatus.REBUILD),
    DELETING_NOVA(VMStatus.DELETING),
    DELETING_FORWARDINGS(VMStatus.DELETING),
    DELETING_NETWORK(VMStatus.DELETING),
    DELETING_SECURITY_GROUP(VMStatus.DELETING),
    CANCELLING_RESERVATION(VMStatus.DELETING),
    RELEASING_ALLOCATION(VMStatus.DELETING),
    DELETED(VMStatus.DELETED),
    DELETE_FAILED(VMStatus.ERROR),
    FAILED(VMStatus.ERROR);

    private final VMStatus vmStatus;

    /** Cleanup is in progress; DELETE_FAILED waits for a new deletion request. */
    public boolean isDeleting() {
        return switch (this) {
            case DELETING_NOVA, DELETING_FORWARDINGS, DELETING_NETWORK,
                    DELETING_SECURITY_GROUP, CANCELLING_RESERVATION, RELEASING_ALLOCATION -> true;
            default -> false;
        };
    }
}
