package me.one_org.melody.Admin.Dashboard;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.TopicPartition;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Service;

import lombok.extern.slf4j.Slf4j;
import me.oneorg.melody.events.Topics;

/**
 * Dashboard ka "queue" card - pehle Redis mail_queue ka size tha. Ab email outbox -> Kafka se jaati hai, to:
 * <ul>
 *   <li>Mail queue = outbox me abhi tak na bheji gayi emails;</li>
 *   <li>Dead-letter = pipeline.dlq.v1 me kitne messages (Kafka offsets se; 30 second cache, 2 second timeout).</li>
 * </ul>
 * JSON shape Django jaisa hi (totalQueued, overallStatus, mailQueueSize, mailDlqSize, queues[]).
 */
@Service
@Slf4j
public class PipelineQueueService {

    private final JdbcClient jdbc;
    private final KafkaAdmin kafkaAdmin;
    private volatile long cachedDlq = 0;
    private volatile Instant cachedAt = Instant.EPOCH;

    public PipelineQueueService(JdbcClient jdbc, KafkaAdmin kafkaAdmin) {
        this.jdbc = jdbc;
        this.kafkaAdmin = kafkaAdmin;
    }

    public Map<String, Object> summary() {
        long mail = jdbc.sql("SELECT count(*) FROM outbox_events WHERE sent_at IS NULL AND topic = :t")
                .param("t", Topics.EMAIL).query(Long.class).single();
        long dlq = dlqSize();

        Map<String, Object> mailQ = new LinkedHashMap<>();
        mailQ.put("queueName", "Mail Dispatch Queue");
        mailQ.put("queueKey", "outbox:" + Topics.EMAIL);
        mailQ.put("size", mail);
        mailQ.put("backpressureStatus", mail >= 50 ? "HIGH" : mail >= 10 ? "ELEVATED" : "HEALTHY");
        mailQ.put("type", "STANDARD");
        mailQ.put("description", "Emails waiting in the outbox to be published to Kafka");
        mailQ.put("safeThreshold", 10);
        mailQ.put("highThreshold", 50);

        Map<String, Object> dlqQ = new LinkedHashMap<>();
        dlqQ.put("queueName", "Pipeline Dead-Letter Queue");
        dlqQ.put("queueKey", Topics.DLQ);
        dlqQ.put("size", dlq);
        dlqQ.put("backpressureStatus", dlq > 0 ? "ALERT" : "HEALTHY");
        dlqQ.put("type", "DLQ");
        dlqQ.put("description", "Activity events that failed after retries - kept 7 days in Kafka (failed emails are dropped, their codes expire)");
        dlqQ.put("safeThreshold", 0);
        dlqQ.put("highThreshold", 5);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalQueued", mail + dlq);
        out.put("overallStatus", dlq > 0 ? "DLQ_ALERT" : mail >= 50 ? "HIGH" : mail >= 10 ? "MODERATE" : "HEALTHY");
        out.put("audioProcessingQueueSize", 0);
        out.put("mailQueueSize", mail);
        out.put("deleteQueueSize", 0);
        out.put("mailDlqSize", dlq);
        out.put("queues", List.of(mailQ, dlqQ));
        out.put("timestamp", Instant.now().toString());
        return out;
    }

    /** pipeline.dlq.v1 me messages (latest - earliest offset). Kafka na mile to pichhla value. */
    long dlqSize() {
        if (Instant.now().isBefore(cachedAt.plusSeconds(30))) return cachedDlq;
        Map<String, Object> props = new HashMap<>(kafkaAdmin.getConfigurationProperties());
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 2000);
        props.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 2000);
        try (AdminClient admin = AdminClient.create(props)) {
            var desc = admin.describeTopics(List.of(Topics.DLQ)).allTopicNames().get(2, TimeUnit.SECONDS);
            Map<TopicPartition, OffsetSpec> earliest = new HashMap<>();
            Map<TopicPartition, OffsetSpec> latest = new HashMap<>();
            desc.get(Topics.DLQ).partitions().forEach(p -> {
                TopicPartition tp = new TopicPartition(Topics.DLQ, p.partition());
                earliest.put(tp, OffsetSpec.earliest());
                latest.put(tp, OffsetSpec.latest());
            });
            var lo = admin.listOffsets(earliest).all().get(2, TimeUnit.SECONDS);
            var hi = admin.listOffsets(latest).all().get(2, TimeUnit.SECONDS);
            long total = 0;
            for (TopicPartition tp : hi.keySet()) total += hi.get(tp).offset() - lo.get(tp).offset();
            cachedDlq = total;
        } catch (Exception e) {
            log.debug("DLQ size unavailable: {}", e.getMessage());
        }
        cachedAt = Instant.now();
        return cachedDlq;
    }
}
