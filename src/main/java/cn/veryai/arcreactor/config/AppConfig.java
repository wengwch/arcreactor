package cn.veryai.arcreactor.config;

import cn.veryai.arcreactor.actor.PekkoRuntime;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.jackson.autoconfigure.JacksonProperties;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

@Configuration
@EnableScheduling
public class AppConfig {

  @Bean
  JsonMapperBuilderCustomizer apiInstantTimeZone(JacksonProperties properties) {
    // Offset-free Instant patterns need a zone on the formatter during deserialization.
    JsonFormat.Value format = JsonFormat.Value.empty().withTimeZone(properties.getTimeZone());
    return builder -> builder.withConfigOverride(Instant.class, override -> override.setFormat(format));
  }

  @Bean
  public RestClient restClient(RestClient.Builder builder, ClientHttpRequestFactoryBuilder<?> requestFactoryBuilder,
      HttpClientSettings httpSettings, PekkoRuntime runtime) {
    Duration requestTimeout = runtime.getConfig().getAskTimeout();
    return builder.requestFactory(requestFactoryBuilder.build(
        httpSettings.withTimeouts(requestTimeout, requestTimeout))).build();
  }

}
