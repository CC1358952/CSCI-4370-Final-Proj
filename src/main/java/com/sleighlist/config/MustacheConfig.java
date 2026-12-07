package com.sleighlist.config;

import org.springframework.boot.autoconfigure.mustache.MustacheResourceTemplateLoader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.samskivert.mustache.Mustache;

/**
 * Renders missing or null template values as empty text instead of failing,
 * so optional fields (a note, a group name) can be left out of the model.
 */
@Configuration
public class MustacheConfig {

    @Bean
    public Mustache.Compiler mustacheCompiler(MustacheResourceTemplateLoader loader) {
        return Mustache.compiler().withLoader(loader).defaultValue("").emptyStringIsFalse(true).zeroIsFalse(true);
    }
}
