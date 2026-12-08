package cn.veryai.arcreactor.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cn.veryai.arcreactor.entity.TrialVoucherEntity;
import cn.veryai.arcreactor.web.params.CreateTrialVoucherParam;
import cn.veryai.arcreactor.web.params.SetHypervisorMaintenancePlanParam;
import cn.veryai.arcreactor.web.params.UpdateInstanceQosParam;
import java.time.Instant;
import java.util.TimeZone;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jackson.autoconfigure.JacksonProperties;
import tools.jackson.databind.json.JsonMapper;

class ApiTimeZoneTest {

  @Test
  void readsAndWritesLocalApiTimesInTheConfiguredZone() {
    JacksonProperties properties = new JacksonProperties();
    properties.setTimeZone(TimeZone.getTimeZone("Asia/Tokyo"));
    JsonMapper.Builder builder = JsonMapper.builder();
    new AppConfig().apiInstantTimeZone(properties).customize(builder);
    JsonMapper mapper = builder.build();

    String expiry = """
        {"expiresAt":"2027-01-01 09:00:00"}
        """;
    String maintenance = """
        {"expectedMaintenanceTime":"2027-01-01 09:00:00"}
        """;
    Instant midnightUtc = Instant.parse("2027-01-01T00:00:00Z");
    assertEquals(midnightUtc, mapper.readValue(expiry, CreateTrialVoucherParam.class).getExpiresAt());
    assertEquals(midnightUtc, mapper.readValue(expiry, UpdateInstanceQosParam.class).getExpiresAt());
    assertEquals(midnightUtc, mapper.readValue(maintenance, SetHypervisorMaintenancePlanParam.class)
        .getExpectedMaintenanceTime());

    TrialVoucherEntity voucher = new TrialVoucherEntity();
    voucher.setExpiresAt(midnightUtc);
    assertEquals("2027-01-01 09:00:00", mapper.valueToTree(voucher).get("expiresAt").asString());
  }
}
