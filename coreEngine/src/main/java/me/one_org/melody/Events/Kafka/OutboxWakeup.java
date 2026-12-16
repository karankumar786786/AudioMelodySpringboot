package me.one_org.melody.Events.Kafka;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * Outbox relay ko "naye outbox rows aaye hain, utha lo" ka signal - ab usi JVM ke andar.
 *
 * Pehle ye Kafka topic outbox.wakeup.v1 pe jaata tha kyunki relay alag service (streams/) me tha.
 * Ab relay coreEngine ke andar hai, to ek Spring event kaafi hai: na Kafka call, na retry.
 * Relay is {@link Signal} event pe sunta hai; app band/restart pe jo rows reh gayi wo relay ka
 * safety sweep utha leta hai.
 */
@Component
public class OutboxWakeup {

    /** Relay ke liye event: bas "check karo", koi data nahi. */
    public record Signal() {}

    private final ApplicationEventPublisher events;

    public OutboxWakeup(ApplicationEventPublisher events) {
        this.events = events;
    }

    /** Relay ko jagao (OutboxWriter commit ke baad bulata hai). */
    public void signal() {
        events.publishEvent(new Signal());
    }
}
