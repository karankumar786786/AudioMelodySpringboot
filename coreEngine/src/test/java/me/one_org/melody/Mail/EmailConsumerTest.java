package me.one_org.melody.Mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;

import me.oneorg.melody.events.EmailRequested;
import me.oneorg.melody.events.EventIds;
import me.oneorg.melody.events.Topics;

/**
 * Unit test: EmailConsumer ko akele check karta hai (pehle streams/ ka EmailSenderTest).
 * Har @Test method ek behaviour check karta hai - method ka naam batata hai kya.
 */
class EmailConsumerTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, SpecificRecord> avro = mock(KafkaTemplate.class);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<byte[], byte[]> dlq = mock(KafkaTemplate.class);

    static class FakeProvider implements MailProvider {
        final List<String> sent = new ArrayList<>();
        Exception failWith;
        boolean auth;
        public String name() { return "fake"; }
        public String send(String to, String subject, String text) throws Exception {
            if (failWith != null) throw failWith;
            sent.add(to + "|" + subject + "|" + text);
            return "id";
        }
        public boolean isAuthError(Throwable e) { return auth; }
    }

    private static EmailRequested email(int attempt) {
        return EmailRequested.newBuilder().setMeta(EventIds.meta("e1", Instant.now(), Instant.now(), "t"))
                .setTo("a@b.com").setKind("LOGIN").setSubject("LOGIN").setBody("123456").setAttempt(attempt).build();
    }

    @Test
    void sendsOnceEvenIfTheSameEventIsDelivered() throws Exception {
        FakeProvider provider = new FakeProvider();
        EmailConsumer sender = new EmailConsumer(provider, avro, dlq);
        assertThat(sender.handle("k", email(0))).isEqualTo(EmailConsumer.Outcome.SENT);
        assertThat(sender.handle("k", email(0))).isEqualTo(EmailConsumer.Outcome.DUPLICATE);
        assertThat(provider.sent).containsExactly("a@b.com|LOGIN|123456");
    }

    @Test
    void schedulesARetryWithBackoffOnTheSameTopic() throws Exception {
        FakeProvider provider = new FakeProvider();
        provider.failWith = new RuntimeException("timeout");
        EmailConsumer sender = new EmailConsumer(provider, avro, dlq);

        assertThat(sender.handle("k", email(0))).isEqualTo(EmailConsumer.Outcome.RETRY);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<ProducerRecord<String, SpecificRecord>> retry = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(avro).send(retry.capture());
        // Alag retry topic nahi: wahi email topic, attempt+1 aur notBefore ke saath
        assertThat(retry.getValue().topic()).isEqualTo(Topics.EMAIL);
        assertThat(retry.getValue().key()).isEqualTo("k");
        EmailRequested next = (EmailRequested) retry.getValue().value();
        assertThat(next.getAttempt()).isEqualTo(1);
        assertThat(next.getNotBefore()).isAfter(Instant.now().plusSeconds(3));
        assertThat(EmailConsumer.retryDelayMs(1)).isEqualTo(5000);
        assertThat(EmailConsumer.retryDelayMs(3)).isEqualTo(20000);
        assertThat(EmailConsumer.retryDelayMs(9)).isEqualTo(30000);
    }

    @Test
    @SuppressWarnings("unchecked")
    void deadLettersAfterThreeAttemptsWithoutTheCode() throws Exception {
        FakeProvider provider = new FakeProvider();
        provider.failWith = new RuntimeException("mailbox unavailable");
        EmailConsumer sender = new EmailConsumer(provider, avro, dlq);

        assertThat(sender.handle("k", email(2))).isEqualTo(EmailConsumer.Outcome.DLQ);
        ArgumentCaptor<ProducerRecord<byte[], byte[]>> record = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(dlq).send(record.capture());
        String body = new String(record.getValue().value());
        assertThat(record.getValue().topic()).isEqualTo(Topics.DLQ);
        assertThat(body).contains("max_retries").doesNotContain("123456");
        verify(avro, never()).send(any(ProducerRecord.class));
    }

    @Test
    void masksAddressesInLogs() {
        assertThat(EmailConsumer.maskedTo("karan@example.com")).isEqualTo("k***@example.com");
    }

    @Test
    void formatsFromHeadersLikeTheBunWorker() {
        assertThat(MailProvider.formatFrom(null, "me@x.com")).isEqualTo("\"One Melody Springboot\" <me@x.com>");
        assertThat(MailProvider.formatFrom("noreply@x.com", "")).isEqualTo("noreply@x.com");
        assertThat(MailProvider.formatFrom("\"A\" <a@x.com>", "")).isEqualTo("\"A\" <a@x.com>");
    }
}
