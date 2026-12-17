package cn.veryai.arcreactor.actor.order.projection;

import cn.veryai.arcreactor.actor.order.OrderActor;
import cn.veryai.arcreactor.actor.order.event.OrderCreated;
import cn.veryai.arcreactor.actor.order.event.OrderEvent;
import cn.veryai.arcreactor.actor.order.event.OrderInsufficientFunds;
import cn.veryai.arcreactor.actor.order.event.OrderLocked;
import cn.veryai.arcreactor.actor.order.event.OrderOperationFailed;
import cn.veryai.arcreactor.actor.order.event.OrderRejected;
import cn.veryai.arcreactor.actor.order.event.OrderSettled;
import cn.veryai.arcreactor.actor.order.event.OrderSettlementRequested;
import cn.veryai.arcreactor.actor.order.projection.mybatis.OrderProjectionMapper;
import cn.veryai.arcreactor.actor.projection.JdbcProjectionSession;
import cn.veryai.arcreactor.i18n.ErrorCode;
import java.time.Instant;
import java.util.Set;
import org.apache.pekko.persistence.query.typed.EventEnvelope;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

public final class OrderProjectionHandler extends JdbcHandler<EventEnvelope<OrderEvent>, JdbcProjectionSession> {
    @Override
    public void process(JdbcProjectionSession session, EventEnvelope<OrderEvent> envelope) {
        String orderId = entityId(envelope.persistenceId());
        OrderProjectionMapper mapper = session.mapper(OrderProjectionMapper.class);
        Long storedProjectionVersion = mapper.findProjectionVersionForUpdate(orderId);
        long projectionVersion = envelope.sequenceNr();
        long previousProjectionVersion = storedProjectionVersion == null ? 0 : storedProjectionVersion;
        if (projectionVersion <= previousProjectionVersion) {
            return;
        }
        if (projectionVersion != previousProjectionVersion + 1) {
            throw new IllegalStateException("Missing order projection events for " + orderId
                    + ": projected " + previousProjectionVersion + ", received " + projectionVersion);
        }
        Instant updatedAt = Instant.ofEpochMilli(envelope.timestamp());
        int written = switch (envelope.event()) {
            case OrderCreated created -> mapper.insertCreated(orderId, created.pricingContext().userId(),
                    created.leaseId(), projectionVersion, updatedAt);
            case OrderLocked locked -> mapper.updateLocked(orderId, locked.result().terms().amount(),
                    Set.copyOf(locked.result().couponIds()), projectionVersion, updatedAt);
            case OrderSettlementRequested ignored ->
                    mapper.updateSettlementRequested(orderId, projectionVersion, updatedAt);
            case OrderSettled settled ->
                    mapper.updateSettled(orderId, settled.deductAmount(), projectionVersion, updatedAt);
            case OrderInsufficientFunds ignored -> mapper.updateInsufficientFunds(orderId,
                    ErrorCode.INSUFFICIENT_FUNDS.name(), projectionVersion, updatedAt);
            case OrderRejected rejected ->
                    mapper.updateRejected(orderId, rejected.error(), projectionVersion, updatedAt);
            case OrderOperationFailed failed ->
                    mapper.updateError(orderId, failed.error(), projectionVersion, updatedAt);
        };
        if (written != 1) {
            throw new IllegalStateException("Order projection changed while applying " + orderId
                    + " event " + projectionVersion);
        }
    }

    static String entityId(String persistenceId) {
        String prefix = OrderActor.ENTITY_TYPE + "|";
        if (persistenceId == null || !persistenceId.startsWith(prefix)
                || persistenceId.substring(prefix.length()).isBlank()) {
            throw new IllegalArgumentException("Unexpected order persistence id: " + persistenceId);
        }
        return persistenceId.substring(prefix.length());
    }
}
