package me.one_org.melody.Events.Kafka;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.redpanda.RedpandaContainer;

import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.KafkaAvroDeserializerConfig;
import io.confluent.kafka.serializers.KafkaAvroSerializer;
import me.oneorg.melody.events.EmailRequested;
import me.oneorg.melody.events.FavouriteChanged;
import me.oneorg.melody.events.Topics;

/**
 * Asli Postgres (saari Flyway migrations) + asli Redpanda: relay rows ko sahi topic pe Avro me bhejta hai,
 * email payload khaali karta hai, retired event types drop karta hai, aur kharab row ko pending rakhta hai.
 */
@Testcontainers(disabledWithoutDocker = true)
class OutboxRelayIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    @Container
    static final RedpandaContainer REDPANDA = new RedpandaContainer("docker.redpanda.com/redpandadata/redpanda:v26.1.20");

    static JdbcTemplate jdbc;
    static TransactionTemplate tx;

    @BeforeAll
    static void migrate() {
        var ds = DataSourceBuilder.create().url(POSTGRES.getJdbcUrl())
                .username(POSTGRES.getUsername()).password(POSTGRES.getPassword()).build();
        Flyway.configure().dataSource(ds)
                .locations("filesystem:../migration/src/main/resources/db/migration")
                .load().migrate();
        jdbc = new JdbcTemplate(ds);
        tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
    }

    private static KafkaTemplate<String, SpecificRecord> avroTemplate() {
        Map<String, Object> p = new HashMap<>();
        p.put("bootstrap.servers", REDPANDA.getBootstrapServers());
        p.put("key.serializer", StringSerializer.class);
        p.put("value.serializer", KafkaAvroSerializer.class);
        p.put("schema.registry.url", REDPANDA.getSchemaRegistryAddress());
        p.put("value.subject.name.strategy", "io.confluent.kafka.serializers.subject.TopicRecordNameStrategy");
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(p));
    }

    private static KafkaTemplate<byte[], byte[]> bytesTemplate() {
        Map<String, Object> p = new HashMap<>();
        p.put("bootstrap.servers", REDPANDA.getBootstrapServers());
        p.put("key.serializer", ByteArraySerializer.class);
        p.put("value.serializer", ByteArraySerializer.class);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(p));
    }

    private static List<ConsumerRecord<String, Object>> consume(String topic, int expected) {
        Map<String, Object> c = new HashMap<>();
        c.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, REDPANDA.getBootstrapServers());
        c.put(ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID());
        c.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        c.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        c.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, KafkaAvroDeserializer.class);
        c.put("schema.registry.url", REDPANDA.getSchemaRegistryAddress());
        c.put(KafkaAvroDeserializerConfig.SPECIFIC_AVRO_READER_CONFIG, true);
        List<ConsumerRecord<String, Object>> out = new ArrayList<>();
        try (KafkaConsumer<String, Object> consumer = new KafkaConsumer<>(c)) {
            consumer.subscribe(List.of(topic));
            long deadline = System.currentTimeMillis() + 20_000;
            while (out.size() < expected && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(out::add);
            }
        }
        return out;
    }

    private static void insert(UUID id, String topic, String key, String payload) {
        jdbc.update("INSERT INTO outbox_events (id, topic, msg_key, payload, source) VALUES (?, ?, ?, CAST(? AS jsonb), 'core-api')",
                id, topic, key, payload);
    }

    @Test
    void publishesToTheNewTopicsDropsRetiredTypesAndKeepsBadRowsPending() {
        UUID favRow = UUID.randomUUID();
        UUID emailRow = UUID.randomUUID();
        UUID retiredRow = UUID.randomUUID();
        UUID badRow = UUID.randomUUID();
        insert(favRow, Topics.FAVOURITE, "u1", "{\"user_id\":\"u1\",\"song_id\":\"s1\",\"added\":true}");
        insert(emailRow, Topics.EMAIL, "hash", "{\"to\":\"a@b.com\",\"kind\":\"LOGIN\",\"subject\":\"LOGIN\",\"body\":\"123456\",\"attempt\":0}");
        insert(retiredRow, Topics.CATALOG_SONG, "s1", "{\"song_id\":\"s1\",\"change\":\"PUBLISHED\",\"title\":\"T\",\"artist_ids\":[\"a1\"],\"status\":\"ACTIVE\"}");
        insert(badRow, Topics.PLAYLIST_SONG, "u", "{\"user_id\":\"u\"}");

        OutboxRelay relay = new OutboxRelay(jdbc, tx, avroTemplate(), bytesTemplate());
        relay.sweep();

        // Favourite -> activity.v1, logical naam header me
        var activity = consume(Topics.ACTIVITY, 1);
        assertThat(activity).hasSize(1);
        assertThat(activity.get(0).value()).isInstanceOf(FavouriteChanged.class);
        assertThat(((FavouriteChanged) activity.get(0).value()).getMeta().getEventId()).isEqualTo(favRow.toString());
        assertThat(new String(activity.get(0).headers().lastHeader(Topics.EVENT_TYPE_HEADER).value(), StandardCharsets.UTF_8))
                .isEqualTo(Topics.FAVOURITE);

        // Email -> notification.email.v1, aur DB me payload khaali
        var emails = consume(Topics.EMAIL, 1);
        assertThat(((EmailRequested) emails.get(0).value()).getBody()).isEqualTo("123456");
        assertThat(jdbc.queryForObject("SELECT payload::text FROM outbox_events WHERE id = ?", String.class, emailRow)).isEqualTo("{}");

        // Retired type publish nahi hota, bas band
        assertThat(jdbc.queryForObject("SELECT last_error FROM outbox_events WHERE id = ?", String.class, retiredRow))
                .isEqualTo("dropped: event type retired");

        // Kharab row error ke saath pending (retry, 5 baar baad DLQ)
        assertThat(jdbc.queryForObject("SELECT sent_at IS NULL AND attempts = 1 FROM outbox_events WHERE id = ?", Boolean.class, badRow)).isTrue();

        // Doosra sweep kuch naya publish nahi karta
        relay.sweep();
        assertThat(consume(Topics.ACTIVITY, 2)).hasSize(1);
    }
}
