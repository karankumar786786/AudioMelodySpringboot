package me.one_org.melody.Events.Kafka;

import java.util.Map;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

import io.confluent.kafka.serializers.KafkaAvroSerializer;

/**
 * Kafka producers (bhejne wale) ki setting.
 * Pehla message bhejne tak Kafka se connect hi nahi hota, isliye Kafka thodi der na mile
 * tab bhi app start ho jaata hai (KafkaWarmup start ke baad connect karta hai).
 */
@Configuration
@EnableConfigurationProperties(EventsProperties.class)
public class KafkaEventsConfig {

    /** Event topics ke liye: key = String, value = Avro (schema Schema Registry se). */
    @Bean
    public ProducerFactory<String, SpecificRecord> avroProducerFactory(KafkaProperties kafkaProperties) {
        Map<String, Object> props = kafkaProperties.buildProducerProperties();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, KafkaAvroSerializer.class);
        // Ek topic (activity.v1) pe kai schemas: subject = "<topic>-<record ka poora naam>"
        props.put("value.subject.name.strategy",
                "io.confluent.kafka.serializers.subject.TopicRecordNameStrategy");
        return new DefaultKafkaProducerFactory<>(props);
    }

    /** Raw bytes wala template: kharab messages ko pipeline.dlq.v1 me bhejne ke liye. */
    @Bean
    public KafkaTemplate<byte[], byte[]> dlqKafkaTemplate(KafkaProperties kafkaProperties) {
        Map<String, Object> props = kafkaProperties.buildProducerProperties();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props));
    }

    /** Avro events bhejne ka template (EventPublisher isko use karta hai). */
    @Bean
    public KafkaTemplate<String, SpecificRecord> avroKafkaTemplate(ProducerFactory<String, SpecificRecord> avroProducerFactory) {
        return new KafkaTemplate<>(avroProducerFactory);
    }
}
