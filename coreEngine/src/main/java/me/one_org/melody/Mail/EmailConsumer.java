package me.one_org.melody.Mail;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import io.micrometer.core.instrument.Metrics;
import lombok.extern.slf4j.Slf4j;
import me.one_org.melody.Aspects.NoLogging;
import me.oneorg.melody.events.EmailRequested;
import me.oneorg.melody.events.Topics;
import tools.jackson.databind.json.JsonMapper;

/**
 * notification.email.v1 ki har request pe email bhejta hai (pehle streams/ ka EmailSender + Bun mail worker).
 *
 * <p>3 koshish: fail hua to wahi email attempt+1 aur notBefore (5s, 10s, 20s baad) ke saath isi topic pe
 * dobara jaata hai - alag retry topic nahi (Aiven pe topics kam hain). Consumer notBefore tak (max 30s) rukta hai.
 * 3 ke baad, ya credentials reject hon to seedha, DLQ (body ke bina) - auth fail pe 30 second bhejna band.
 * Metrics (alerts ke liye): mail.sent, mail.send.failures, mail.dlq.pushed.
 * Body me OTP ho sakta hai: body kabhi log nahi hoti, DLQ me bhi nahi jaati.
 */
@NoLogging
@Component
@ConditionalOnProperty(name = "melody.kafka-consumers.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class EmailConsumer {

    public static final int MAX_ATTEMPTS = 3;
    static final Duration AUTH_FAILURE_PAUSE = Duration.ofSeconds(30);

    private final MailProvider provider;
    private final KafkaTemplate<String, SpecificRecord> avro;
    private final KafkaTemplate<byte[], byte[]> dlq;
    private final JsonMapper json = JsonMapper.builder().build();
    /** Kaunse event_id:attempt bhej chuke - rebalance ke baad dobara aaye to email do baar na jaaye. */
    private final Cache<String, Boolean> sent = Caffeine.newBuilder().maximumSize(100_000)
            .expireAfterWrite(Duration.ofHours(24)).build();

    public EmailConsumer(MailProvider provider, KafkaTemplate<String, SpecificRecord> avroKafkaTemplate,
                         KafkaTemplate<byte[], byte[]> dlqKafkaTemplate) {
        this.provider = provider;
        this.avro = avroKafkaTemplate;
        this.dlq = dlqKafkaTemplate;
    }

    /** Retry ka wait: 5s, 10s, 20s ... max 30s. */
    public static long retryDelayMs(int attempt) {
        return Math.min(5000L * (1L << Math.max(0, attempt - 1)), 30_000L);
    }

    /** Naya ya retry wala email: notBefore ho to tab tak (max 30s) ruko, phir bhejo. */
    @KafkaListener(id = "email", idIsGroup = false, topics = Topics.EMAIL, containerFactory = "emailFactory")
    public void onEmail(ConsumerRecord<String, EmailRequested> record) throws InterruptedException {
        EmailRequested email = record.value();
        if (email == null) return;
        if (email.getNotBefore() != null) {
            long wait = email.getNotBefore().toEpochMilli() - System.currentTimeMillis();
            if (wait > 0) Thread.sleep(Math.min(wait, 30_000L));
        }
        handle(record.key(), email);
    }

    enum Outcome { SENT, DUPLICATE, RETRY, DLQ }

    Outcome handle(String key, EmailRequested email) throws InterruptedException {
        String dedupeKey = email.getMeta().getEventId() + ":" + email.getAttempt();
        if (sent.getIfPresent(dedupeKey) != null) return Outcome.DUPLICATE;
        try {
            String id = provider.send(email.getTo(), email.getSubject(), email.getBody());
            sent.put(dedupeKey, Boolean.TRUE);
            Metrics.counter("mail.sent", "provider", provider.name()).increment();
            log.info("Mail sent via {} ({}, kind {}): {}", provider.name(), maskedTo(email.getTo()), email.getKind(), id);
            return Outcome.SENT;
        } catch (Exception e) {
            Metrics.counter("mail.send.failures", "provider", provider.name()).increment();
            int attempt = email.getAttempt() + 1;
            if (provider.isAuthError(e)) {
                deadLetter(key, email, attempt, e, "auth");
                log.error("[AUTH FAILURE] {} rejected the credentials; email moved to {}, pausing {}s",
                        provider.name(), Topics.DLQ, AUTH_FAILURE_PAUSE.toSeconds());
                Thread.sleep(AUTH_FAILURE_PAUSE.toMillis());
                return Outcome.DLQ;
            }
            if (attempt >= MAX_ATTEMPTS) {
                deadLetter(key, email, attempt, e, "max_retries");
                log.error("[MAX RETRIES] Email to {} failed {} times; moved to {}", maskedTo(email.getTo()), attempt, Topics.DLQ);
                return Outcome.DLQ;
            }
            long delay = retryDelayMs(attempt);
            EmailRequested retry = EmailRequested.newBuilder(email)
                    .setAttempt(attempt)
                    .setNotBefore(Instant.now().plusMillis(delay))
                    .build();
            ProducerRecord<String, SpecificRecord> again = new ProducerRecord<>(Topics.EMAIL, key, retry);
            again.headers().add(Topics.EVENT_TYPE_HEADER, Topics.EMAIL.getBytes(StandardCharsets.UTF_8));
            avro.send(again);
            log.warn("[RETRY {}/{}] Email to {} in {}s: {}", attempt, MAX_ATTEMPTS, maskedTo(email.getTo()), delay / 1000, e.getMessage());
            return Outcome.RETRY;
        }
    }

    /** Email ko DLQ me bhejo - body ke bina (OTP leak na ho). */
    private void deadLetter(String key, EmailRequested email, int attempts, Exception e, String reason) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("to", email.getTo());
        entry.put("kind", email.getKind());
        entry.put("subject", email.getSubject());
        entry.put("retries", attempts);
        String message = String.valueOf(e.getMessage());
        entry.put("error", message.length() > 500 ? message.substring(0, 500) + "…" : message);
        entry.put("reason", reason);
        entry.put("failedAt", Instant.now().toString());
        ProducerRecord<byte[], byte[]> record = new ProducerRecord<>(Topics.DLQ,
                key == null ? null : key.getBytes(StandardCharsets.UTF_8),
                json.writeValueAsBytes(entry));
        record.headers().add("source-topic", Topics.EMAIL.getBytes(StandardCharsets.UTF_8));
        dlq.send(record);
        Metrics.counter("mail.dlq.pushed", "reason", reason).increment();
    }

    /** Log ke liye email chhupao: abc@x.com -> a***@x.com. */
    static String maskedTo(String to) {
        int at = to == null ? -1 : to.indexOf('@');
        if (at <= 1) return "***";
        return to.charAt(0) + "***" + to.substring(at);
    }
}
