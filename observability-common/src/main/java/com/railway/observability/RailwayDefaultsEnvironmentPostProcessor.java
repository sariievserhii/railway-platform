package com.railway.observability;

import org.jspecify.annotations.NullMarked;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Comparator;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Loads the platform-wide configuration defaults shipped by shared modules
 * ({@code classpath*:META-INF/railway/defaults/*.yml}) with the <b>lowest</b> precedence.
 * <p>
 * Each service's application.yml, profile files, environment variables and test properties all override them,
 * so a service only states what is specific to it. (Spring Boot's {@code spring.config.import} would do the
 * opposite: imported files take precedence over the importing one.)
 */
@NullMarked
public class RailwayDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String LOCATION = "classpath*:META-INF/railway/defaults/*.yml";
    static final String SOURCE_PREFIX = "railwayDefaults: ";

    private final YamlPropertySourceLoader yaml = new YamlPropertySourceLoader();

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver().getResources(LOCATION);
            Arrays.sort(files, Comparator.comparing(r -> String.valueOf(r.getFilename())));
            for (Resource file : files) {
                for (PropertySource<?> source : yaml.load(SOURCE_PREFIX + file.getFilename(), file)) {
                    environment.getPropertySources().addLast(source);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot load " + LOCATION, e);
        }
    }

    /** Run after Spring Boot has loaded application.yml, so {@code addLast} really means "below everything". */
    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
