package cn.veryai.arcreactor.actor.projection;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.pekko.Done;
import org.apache.pekko.projection.javadsl.Handler;
import org.apache.pekko.projection.jdbc.javadsl.JdbcHandler;

/** Commits an idempotent JDBC handler before acknowledging an at-least-once projection. */
public final class AsyncJdbcProjectionHandler<Envelope> extends Handler<Envelope> {
    private final DataSource dataSource;
    private final SqlSessionFactory sqlSessionFactory;
    private final JdbcHandler<Envelope, JdbcProjectionSession> delegate;
    private final Executor executor;

    public AsyncJdbcProjectionHandler(DataSource dataSource, SqlSessionFactory sqlSessionFactory,
            JdbcHandler<Envelope, JdbcProjectionSession> delegate, Executor executor) {
        this.dataSource = dataSource;
        this.sqlSessionFactory = sqlSessionFactory;
        this.delegate = delegate;
        this.executor = executor;
    }

    @Override
    public CompletionStage<Done> process(Envelope envelope) {
        return CompletableFuture.supplyAsync(() -> {
            try (var session = new JdbcProjectionSession(dataSource, sqlSessionFactory)) {
                try {
                    delegate.process(session, envelope);
                    // The projection may save its offset only after this transaction commits.
                    // A crash before offset persistence redelivers the event; projection_version deduplicates it.
                    session.commit();
                    return Done.getInstance();
                } catch (Exception | Error failure) {
                    try {
                        session.rollback();
                    } catch (RuntimeException | Error rollbackFailure) {
                        failure.addSuppressed(rollbackFailure);
                    }
                    throw new CompletionException(failure);
                }
            }
        }, executor);
    }

    @Override
    public CompletionStage<Done> start() {
        return CompletableFuture.runAsync(delegate::start, executor).thenApply(ignored -> Done.getInstance());
    }

    @Override
    public CompletionStage<Done> stop() {
        return CompletableFuture.runAsync(delegate::stop, executor).thenApply(ignored -> Done.getInstance());
    }
}
