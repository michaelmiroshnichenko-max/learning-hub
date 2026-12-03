package dev.learninghub.shared;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import io.quarkus.jackson.ObjectMapperCustomizer;
import jakarta.inject.Singleton;
import java.io.IOException;

/**
 * The owner always comes from {@link CurrentUser}, never from the client (FR-9): a request body with
 * {@code ownerId} (any value, also null or the caller's own id) is rejected with 422 instead of being ignored.
 * Other unknown properties are still ignored; {@code FAIL_ON_UNKNOWN_PROPERTIES} stays off.
 */
@Singleton
public class RejectOwnerIdCustomizer implements ObjectMapperCustomizer {

    static final String OWNER_ID = "ownerId";

    @Override
    public void customize(ObjectMapper objectMapper) {
        objectMapper.addHandler(new DeserializationProblemHandler() {
            // Jackson asks problem handlers about every unknown property, also when unknown properties are ignored.
            @Override
            public boolean handleUnknownProperty(DeserializationContext ctxt, JsonParser p,
                    JsonDeserializer<?> deserializer, Object beanOrClass, String propertyName) throws IOException {
                if (OWNER_ID.equals(propertyName)) {
                    throw UnrecognizedPropertyException.from(p, beanOrClass, propertyName, null);
                }
                return false;
            }
        });
    }
}
