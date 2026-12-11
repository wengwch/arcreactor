package cn.veryai.arcreactor.config;

import com.typesafe.config.Config;
import io.asyncer.r2dbc.mysql.MySqlConnectionFactoryProvider;
import io.r2dbc.spi.ConnectionFactoryOptions;
import org.apache.pekko.actor.typed.ActorSystem;
import org.apache.pekko.persistence.r2dbc.ConnectionFactoryProvider.ConnectionFactoryOptionsCustomizer;

/** Keeps UTC DATETIME values and SQL session timestamps aligned for Pekko R2DBC. */
public final class UtcMySqlConnectionFactoryOptionsCustomizer implements ConnectionFactoryOptionsCustomizer {

  // Pekko creates customizers reflectively using this constructor signature.
  public UtcMySqlConnectionFactoryOptionsCustomizer(ActorSystem<?> system) {}

  @Override
  public ConnectionFactoryOptions.Builder apply(ConnectionFactoryOptions.Builder builder, Config config) {
    // Applied after Pekko 1.2.0 sets connectionTimeZone to SERVER.
    return builder
        .option(MySqlConnectionFactoryProvider.CONNECTION_TIME_ZONE, "UTC")
        .option(MySqlConnectionFactoryProvider.FORCE_CONNECTION_TIME_ZONE_TO_SESSION, true)
        .option(MySqlConnectionFactoryProvider.PRESERVE_INSTANTS, true);
  }
}
