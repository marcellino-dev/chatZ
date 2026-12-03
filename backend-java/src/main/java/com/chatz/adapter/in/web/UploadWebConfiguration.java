package com.chatz.adapter.in.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class UploadWebConfiguration {
    @Bean
    Path uploadsDirectory(@Value("${chatz.uploads-dir}") String configuredDirectory) {
        Path directory = Path.of(configuredDirectory).toAbsolutePath().normalize();
        try {
            Files.createDirectories(directory);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not create uploads directory", exception);
        }
        return directory;
    }

    @Bean
    WebMvcConfigurer uploadResourceHandler(Path uploadsDirectory) {
        String location = uploadsDirectory.toUri().toString();
        return new WebMvcConfigurer() {
            @Override
            public void addResourceHandlers(ResourceHandlerRegistry registry) {
                registry.addResourceHandler("/uploads/**").addResourceLocations(location);
            }
        };
    }
}
