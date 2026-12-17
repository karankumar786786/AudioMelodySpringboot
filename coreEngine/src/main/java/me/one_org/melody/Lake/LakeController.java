package me.one_org.melody.Lake;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /webhook/lake/aggregate - audioProcessing ka Inngest cron har ghante bulata hai (X-API-KEY, admin chain).
 * Fail ho (bucket/DB/Kafka down) to 500 - Inngest khud retry karta hai, aur watermark ki wajah se dobara
 * chalana safe hai.
 */
@RestController
public class LakeController {

    private final HourlyAggregator aggregator;

    public LakeController(HourlyAggregator aggregator) {
        this.aggregator = aggregator;
    }

    @PostMapping("/webhook/lake/aggregate")
    public HourlyAggregator.Result aggregate() {
        return aggregator.run();
    }
}
