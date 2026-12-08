package cn.veryai.arcreactor.actor.hypervisor.serialization;

import com.fasterxml.jackson.databind.util.StdConverter;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Older maintenance events and commands stored Shanghai local time without an offset. */
public final class MaintenanceTimeReader extends StdConverter<String, Instant> {
    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ISO_DATE_TIME.withZone(ZoneId.of("Asia/Shanghai"));

    @Override
    public Instant convert(String value) {
        return FORMAT.parse(value, Instant::from);
    }
}
