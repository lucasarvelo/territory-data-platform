package com.lucasarvelo.territory.api.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;

/**
 * Serves the built SPA from {@code classpath:/static/} and forwards non-API, non-asset paths
 * to {@code /index.html} so React Router deep links work. Unknown {@code /api/**} paths return
 * {@code null} (handled as a JSON 404 by the API advice).
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private static final String API_EXCLUDED = "api";
    private static final String ACTUATOR_EXCLUDED = "actuator";
    private static final String DOCS_EXCLUDED = "v3";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        String firstSegment = resourcePath.contains("/")
                                ? resourcePath.substring(0, resourcePath.indexOf('/'))
                                : resourcePath;
                        if (API_EXCLUDED.equals(firstSegment)
                                || ACTUATOR_EXCLUDED.equals(firstSegment)
                                || DOCS_EXCLUDED.equals(firstSegment)) {
                            return null;
                        }
                        if (!resourcePath.isEmpty()) {
                            Resource requested = location.createRelative(resourcePath);
                            if (requested.exists() && requested.isReadable()) {
                                return requested;
                            }
                        }
                        Resource index = new ClassPathResource("/static/index.html");
                        return index.exists() ? index : null;
                    }
                });
    }
}
