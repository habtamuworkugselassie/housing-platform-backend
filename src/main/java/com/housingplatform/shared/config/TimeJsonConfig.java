package com.housingplatform.shared.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Every moment the server sends says which clock it is on.
 *
 * <p>A {@code LocalDateTime} is UTC here, but it used to leave as {@code 2026-12-22T16:47:38} with
 * no zone, and each reader guessed: a browser took it for its own local time, so a person in Addis
 * Ababa saw every time three hours early, and the app sometimes converted and sometimes did not. It
 * now leaves as {@code 2026-12-22T16:47:38Z}, which every client reads as the same instant and
 * shows in the reader's device time.
 *
 * <p>Coming in, a time with a zone ({@code ...Z}, {@code ...+03:00}) is converted to UTC. One with
 * none is taken as UTC, as it always was, so nothing already stored or sent by an older app moves.
 * A date with no time ({@code LocalDate}) is not a moment and is left alone.
 */
@Configuration
public class TimeJsonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer momentsCarryTheirZone() {
        return builder ->
                builder.serializerByType(LocalDateTime.class, new UtcSerializer())
                        .deserializerByType(LocalDateTime.class, new UtcDeserializer());
    }

    static final class UtcSerializer extends JsonSerializer<LocalDateTime> {
        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializerProvider provider)
                throws IOException {
            gen.writeString(DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(value) + "Z");
        }
    }

    static final class UtcDeserializer extends JsonDeserializer<LocalDateTime> {
        @Override
        public LocalDateTime deserialize(JsonParser parser, DeserializationContext context)
                throws IOException {
            String text = parser.getValueAsString();
            if (text == null || text.isBlank()) return null;
            text = text.trim();
            try {
                return OffsetDateTime.parse(text)
                        .withOffsetSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime();
            } catch (DateTimeParseException noZone) {
                try {
                    return LocalDateTime.parse(text);
                } catch (DateTimeParseException notADateTime) {
                    return (LocalDateTime)
                            context.handleWeirdStringValue(
                                    LocalDateTime.class, text, "not a date and time");
                }
            }
        }
    }
}
