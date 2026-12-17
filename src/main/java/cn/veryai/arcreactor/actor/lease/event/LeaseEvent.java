package cn.veryai.arcreactor.actor.lease.event;

import java.io.Serializable;

public sealed interface LeaseEvent extends Serializable permits LeaseCreated, RenewalPlanChanged,
    AutoRenewConfigured, RenewalStarted, PurchaseRequested, PurchaseLocked,
    SettlementRequested, SettlementCompleted, PeriodEnded, PeriodStarted, LeaseSuspended,
    LeaseTerminationStarted, LeaseTerminationPrepared, LeaseTerminated, InstanceCreationRequested {}
