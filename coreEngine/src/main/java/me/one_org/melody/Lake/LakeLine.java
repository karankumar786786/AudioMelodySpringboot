package me.one_org.melody.Lake;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import org.apache.avro.specific.SpecificRecord;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.databind.json.JsonMapper;

/**
 * Lake file ki ek line, wapas Avro event ke roop me. partition + offset se hourly job duplicate pehchanta hai.
 * event null ho sakta hai (anjaan type) - tab bhi offset ginti me aata hai taaki watermark aage badhe.
 */
public record LakeLine(int partition, long offset, String type, SpecificRecord event) {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Logger LOG = LoggerFactory.getLogger(LakeLine.class);

    /** Ek .jsonl.gz file padho. Kharab line chhod do (log karke) - ek line poori file na roke. */
    @SuppressWarnings("unchecked")
    public static List<LakeLine> parse(String key, byte[] gzipped) {
        List<LakeLine> out = new ArrayList<>();
        try (var reader = new BufferedReader(new InputStreamReader(
                new GZIPInputStream(new ByteArrayInputStream(gzipped)), StandardCharsets.UTF_8))) {
            String text;
            int lineNo = 0;
            while ((text = reader.readLine()) != null) {
                lineNo++;
                if (text.isBlank()) continue;
                try {
                    Map<String, Object> line = JSON.readValue(text, Map.class);
                    String type = (String) line.get("type");
                    SpecificRecord event = AvroJson.fromMap(type, (Map<String, Object>) line.get("event"));
                    out.add(new LakeLine(((Number) line.get("partition")).intValue(),
                            ((Number) line.get("offset")).longValue(), type, event));
                } catch (RuntimeException e) {
                    LOG.warn("[LAKE] {} line {} skipped: {}", key, lineNo, e.getMessage());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read lake file " + key, e);
        }
        return out;
    }
}
