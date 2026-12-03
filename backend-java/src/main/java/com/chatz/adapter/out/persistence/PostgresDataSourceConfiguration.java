package com.chatz.adapter.out.persistence;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Configuration
public class PostgresDataSourceConfiguration {
    @Bean
    DataSource dataSource(
            @Value("${chatz.database-url}") String databaseUrl,
            @Value("${DB_USERNAME:}") String configuredUsername,
            @Value("${DB_PASSWORD:}") String configuredPassword
    ) {
        databaseUrl = unquote(databaseUrl);
        configuredUsername = unquote(configuredUsername);
        configuredPassword = unquote(configuredPassword);
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setDriverClassName("org.postgresql.Driver");

        if (databaseUrl.startsWith("jdbc:postgresql://")) {
            dataSource.setJdbcUrl(databaseUrl);
            if (!configuredUsername.isBlank()) {
                dataSource.setUsername(configuredUsername);
            }
            if (!configuredPassword.isBlank()) {
                dataSource.setPassword(configuredPassword);
            }
        } else {
            URI uri = URI.create(databaseUrl);
            if (!"postgresql".equals(uri.getScheme()) && !"postgres".equals(uri.getScheme())) {
                throw new IllegalArgumentException("DATABASE_URL deve apontar para PostgreSQL");
            }
            dataSource.setJdbcUrl(toJdbcUrl(uri));
            String[] credentials = credentials(uri.getRawUserInfo());
            dataSource.setUsername(configuredUsername.isBlank() ? credentials[0] : configuredUsername);
            dataSource.setPassword(configuredPassword.isBlank() ? credentials[1] : configuredPassword);
        }

        dataSource.setMaximumPoolSize(10);
        dataSource.setInitializationFailTimeout(-1);
        dataSource.setPoolName("chatz-java-pool");
        return dataSource;
    }

    private String toJdbcUrl(URI uri) {
        StringBuilder url = new StringBuilder("jdbc:postgresql://")
                .append(uri.getHost());
        if (uri.getPort() >= 0) {
            url.append(':').append(uri.getPort());
        }
        url.append(uri.getRawPath());

        List<String> query = new ArrayList<>();
        if (uri.getRawQuery() != null) {
            for (String parameter : uri.getRawQuery().split("&")) {
                if (!parameter.startsWith("schema=")) {
                    query.add(parameter);
                }
            }
        }
        if (query.stream().noneMatch(value -> value.startsWith("currentSchema="))) {
            query.add("currentSchema=public");
        }
        return url.append('?').append(String.join("&", query)).toString();
    }

    private String[] credentials(String rawUserInfo) {
        if (rawUserInfo == null) {
            return new String[]{"", ""};
        }
        int separator = rawUserInfo.indexOf(':');
        if (separator < 0) {
            return new String[]{decode(rawUserInfo), ""};
        }
        return new String[]{
                decode(rawUserInfo.substring(0, separator)),
                decode(rawUserInfo.substring(separator + 1))
        };
    }

    private String decode(String value) {
        return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private String unquote(String value) {
        if (value != null && value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}
