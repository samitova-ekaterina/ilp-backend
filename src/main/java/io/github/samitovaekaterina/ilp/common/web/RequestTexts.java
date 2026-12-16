package io.github.samitovaekaterina.ilp.common.web;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.deser.jdk.StringDeserializer;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.module.SimpleModule;

/** Reads the texts of a request and refuses a text with the zero character, which the database cannot store. */
@Configuration
public class RequestTexts {

    private static final int ZERO_CHARACTER = 0;

    @Bean
    JacksonModule textsWithoutTheZeroCharacter() {
        return new SimpleModule("texts-without-the-zero-character").addDeserializer(String.class, new TextReader());
    }

    /** The reader of texts that refuses a text with the zero character. */
    static final class TextReader extends StringDeserializer {

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) {
            String text = super.deserialize(parser, context);
            if (text != null && text.indexOf(ZERO_CHARACTER) >= 0) {
                // Answered as a body that cannot be read, without a field: a user cannot type this character.
                throw MismatchedInputException.from(parser, String.class, "A text holds the zero character.");
            }
            return text;
        }
    }
}
