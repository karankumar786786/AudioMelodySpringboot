package me.one_org.melody.Events.Kafka;

import java.util.HashMap;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.util.backoff.FixedBackOff;

import io.confluent.kafka.serializers.KafkaAvroDeserializer;
import io.confluent.kafka.serializers.KafkaAvroDeserializerConfig;
import me.oneorg.melody.events.Topics;

/**
 * coreEngine ke Kafka consumers (mail, activity) ki common setting - pehle streams/ me thi.
 *
 * <p>Jo record padha na ja sake ya baar baar fail ho wo pipeline.dlq.v1 me jaata hai (original bytes + error headers).
 * KAFKA_CONSUMERS_ENABLED=false se saare consumers band: dev aur prod ek hi Aiven share karein to sirf ek
 * jagah consumers chalein (warna messages bant jaayenge ya emails do baar jaayengi).
 */
@Configuration
@EnableKafka
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
public class KafkaConsumersConfig {

    private final KafkaProperties kafkaProperties;

    public KafkaConsumersConfig(KafkaProperties kafkaProperties) {
        this.kafkaProperties = kafkaProperties;
    }

    /** Fail records ko pipeline.dlq.v1 me bhejne wala recoverer. */
    @Bean
    public DeadLetterPublishingRecoverer deadLetterRecoverer(KafkaTemplate<byte[], byte[]> dlqKafkaTemplate) {
        return new DeadLetterPublishingRecoverer(dlqKafkaTemplate, (record, ex) -> new TopicPartition(Topics.DLQ, -1));
    }

    /** Consumer settings: group id, Avro (specific classes) Schema Registry se, auto-commit band. */
    public Map<String, Object> consumerProps(String groupId) {
        Map<String, Object> props = new HashMap<>(kafkaProperties.buildConsumerProperties());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ErrorHandlingDeserializer.class);
        props.put(ErrorHandlingDeserializer.VALUE_DESERIALIZER_CLASS, KafkaAvroDeserializer.class);
        props.put(KafkaAvroDeserializerConfig.SPECIFIC_AVRO_READER_CONFIG, true);
        return props;
    }

    /** Ek ek record wala listener (emails: har email apna alag kaam). Recoverer batata hai fail record ka kya karna hai. */
    public ConcurrentKafkaListenerContainerFactory<String, Object> recordFactory(
            String groupId, ConsumerRecordRecoverer recoverer) {
        ConcurrentKafkaListenerContainerFactory<String, Object> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(consumerProps(groupId)));
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, new FixedBackOff(2000L, 2)));
        return factory;
    }

    /**
     * Batch listener: har poll {@code fetchWaitMs} tak data jama hone deta hai, taaki sinks ko har event pe ek
     * write ke bajaye chhota batch mile.
     */
    public ConcurrentKafkaListenerContainerFactory<String, Object> batchFactory(
            String groupId, int fetchWaitMs, DeadLetterPublishingRecoverer recoverer) {
        Map<String, Object> props = consumerProps(groupId);
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 500);
        props.put(ConsumerConfig.FETCH_MIN_BYTES_CONFIG, 64 * 1024);
        props.put(ConsumerConfig.FETCH_MAX_WAIT_MS_CONFIG, fetchWaitMs);
        ConcurrentKafkaListenerContainerFactory<String, Object> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(new DefaultKafkaConsumerFactory<>(props));
        factory.setBatchListener(true);
        factory.setCommonErrorHandler(new DefaultErrorHandler(recoverer, new FixedBackOff(2000L, 3)));
        return factory;
    }
}
