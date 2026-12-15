package com.zufar.icedlatte.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.DriverManager;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.zufar.icedlatte.favorite.repository.FavoriteRepository;
import com.zufar.icedlatte.supportchat.repository.SupportConversationRepository;

class NativeWriteSchemaIntegrationTest {
    @ParameterizedTest
    @ValueSource(strings = {"public", "iced_latte"})
    void favouriteAndSupportWritesUseTheSelectedConnectionSchema(String schema) throws Exception {
        try (var postgres = new PostgreSQLContainer("postgres:13.11-bullseye")) {
            postgres.start();
            try (var connection = DriverManager.getConnection(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
                var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                if (!schema.equals("public")) {
                    jdbc.execute("CREATE SCHEMA iced_latte");
                }
                connection.setSchema(schema);
                jdbc.execute(
                        "CREATE TABLE favorite_list (id uuid PRIMARY KEY, user_id uuid UNIQUE, updated_at timestamp)");
                jdbc.execute("""
                        CREATE TABLE favorite_item (id uuid PRIMARY KEY,
                            favorite_id uuid REFERENCES favorite_list(id), product_id uuid, version integer,
                            UNIQUE(favorite_id, product_id))
                        """);
                jdbc.execute("""
                        CREATE TABLE support_conversations (id uuid PRIMARY KEY, user_id uuid UNIQUE,
                            created_at timestamp, updated_at timestamp, last_message_at timestamp)
                        """);
                var parameters = Map.of(
                        "id", UUID.randomUUID(),
                        "userId", UUID.randomUUID(),
                        "favoriteListId", UUID.randomUUID(),
                        "productId", UUID.randomUUID(),
                        "conversationId", UUID.randomUUID());
                var writes = new NamedParameterJdbcTemplate(jdbc);
                var list = new java.util.HashMap<>(parameters);
                list.put("id", parameters.get("favoriteListId"));
                writes.update(query(FavoriteRepository.class, "insertFavoriteListIfAbsent"), list);
                writes.update(query(FavoriteRepository.class, "insertFavoriteListIfAbsent"), list);
                writes.update(query(FavoriteRepository.class, "insertFavoriteItemIfAbsent"), parameters);
                writes.update(query(FavoriteRepository.class, "insertFavoriteItemIfAbsent"), parameters);
                writes.update(query(FavoriteRepository.class, "touchFavoriteList"), parameters);
                var conversation = new java.util.HashMap<>(parameters);
                conversation.put("id", parameters.get("conversationId"));
                writes.update(
                        query(SupportConversationRepository.class, "insertOpenConversationIfAbsent"), conversation);
                writes.update(
                        query(SupportConversationRepository.class, "insertOpenConversationIfAbsent"), conversation);
                writes.update(query(SupportConversationRepository.class, "touchLastMessageAt"), parameters);
                assertThat(jdbc.queryForObject(
                                "SELECT count(*) FROM favorite_list WHERE updated_at IS NOT NULL", Integer.class))
                        .isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM favorite_item WHERE version = 0", Integer.class))
                        .isEqualTo(1);
                assertThat(jdbc.queryForObject(
                                "SELECT count(*) FROM support_conversations WHERE last_message_at IS NOT NULL",
                                Integer.class))
                        .isEqualTo(1);
                assertThat(jdbc.queryForObject("SELECT current_schema()", String.class))
                        .isEqualTo(schema);
            }
        }
    }

    private static String query(Class<?> repository, String method) {
        return Arrays.stream(repository.getDeclaredMethods())
                .filter(candidate -> candidate.getName().equals(method))
                .findFirst()
                .orElseThrow()
                .getAnnotation(Query.class)
                .value();
    }
}
