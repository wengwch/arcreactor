package cn.veryai.arcreactor.repo;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.function.Function;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class HardwareTypeCache<T> {
    private final Cache<String, T> cache = Caffeine.newBuilder()
            .maximumSize(1024)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();

    T get(String id, Function<String, T> loader) {
        return cache.get(id, loader);
    }

    int invalidateAfterWrite(int affectedRows) {
        if (affectedRows == 0) {
            return affectedRows;
        }
        // Distinct cache keys can identify the same row under the database collation.
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cache.invalidateAll();
                }
            });
        } else {
            cache.invalidateAll();
        }
        return affectedRows;
    }
}
