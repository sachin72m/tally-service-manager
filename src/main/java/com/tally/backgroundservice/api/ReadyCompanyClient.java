package com.tally.backgroundservice.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tally.backgroundservice.model.AppSettings;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Calls the CNF Agent API (POST, API key in the JSON body).
 *
 * Response rs = 0 : data[] holds Location_Code values  -> companies to process
 * Response rs = 1 : data is null                       -> nothing to process
 *
 * For BOTH answers the API's own "msg" is returned, so the caller can log it
 * exactly as the API sent it (for example "API Key is invalid.").
 * Real problems (no internet, timeout, HTTP status other than 200, unreadable JSON)
 * throw an exception.
 */
public class ReadyCompanyClient {

    /** What one API call returned: the codes (maybe empty) and the API's own message. */
    public record Result(List<String> codes, String message) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    /** Calls the API once. */
    public Result fetchReadyCodes(AppSettings settings) throws IOException, InterruptedException {
        // The API key travels in the BODY: {"APIKey": "..."}
        String key = settings.apiKey == null ? "" : settings.apiKey.trim();
        String body = MAPPER.writeValueAsString(Map.of("APIKey", key));

        HttpRequest request = HttpRequest.newBuilder(URI.create(settings.apiUrl.trim()))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = http.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        if (response.statusCode() != 200) {
            throw new IOException("API returned HTTP " + response.statusCode());
        }
        return parse(response.body());
    }

    /** Reads rs, msg and data[].Location_Code from the response text. */
    static Result parse(String json) throws IOException {
        if (json == null || json.isBlank()) {
            throw new IOException("API returned an empty response.");
        }
        JsonNode root = MAPPER.readTree(json);

        JsonNode rsNode = root.get("rs");
        if (rsNode == null) {
            throw new IOException("Unexpected API format: field 'rs' is missing.");
        }
        int rs = rsNode.asInt(-1);

        JsonNode msgNode = root.get("msg");
        String message = (msgNode == null || msgNode.isNull()) ? "" : msgNode.asText();

        List<String> codes = new ArrayList<>();

        if (rs == 0) {
            JsonNode data = root.get("data");
            if (data != null && data.isArray()) {
                for (JsonNode item : data) {
                    JsonNode code = item.get("Location_Code");
                    if (code != null && !code.isNull() && !code.asText().isBlank()) {
                        codes.add(code.asText().trim());
                    }
                }
            }
        } else if (rs != 1) {
            // The IT team says only 0 and 1 exist; anything else is unexpected.
            throw new IOException("Unexpected API status rs=" + rs + ": " + message);
        }
        // rs = 1 -> codes stay empty, message is the API's own text.

        return new Result(codes, message);
    }
}