
package com.DigiTwin.demo.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import com.DigiTwin.demo.Model.DevSettings;
import com.DigiTwin.demo.Repository.DevSettingsRepository;
import com.DigiTwin.demo.Tools.ToolDefinitions;

@Service
public class AIService {

    private final WebClient.Builder builder;
    private final ResourceLoader resourceLoader;
    private final DevSettingsRepository settingsRepository;

    private final String configuredUrl;
    private final String configuredModel;

    private static final int NUM_CTX = 163840;
    private static final int NUM_PREDICT = 40960;

    public AIService(
            WebClient.Builder builder,
            ResourceLoader resourceLoader,
            DevSettingsRepository settingsRepository,
            @Value("${ollama.base-url:http://host.docker.internal:11434}") String baseUrl,
            @Value("${ollama.model:qwen3.5:9b}") String model) {

        this.builder = builder;
        this.resourceLoader = resourceLoader;
        this.settingsRepository = settingsRepository;
        this.configuredUrl = baseUrl;
        this.configuredModel = model;
    }

    // NORMALE CHAT

    public Map<String, Object> askAI(String question) {
        return sendToOllama(question, false, null);
    }

    // STREAMING CHAT

    public Map<String, Object> askAIStreaming(
            String question,
            Consumer<Map<String, Object>> onUpdate) {

        return sendToOllama(question, true, onUpdate);
    }

    // VERSTUUR BERICHT NAAR OLLAMA

    private Map<String, Object> sendToOllama(
            String question,
            boolean streaming,
            Consumer<Map<String, Object>> onUpdate) {

        try {
            // Controleer of scenario-building mode actief is.
            boolean scenarioMode = question.startsWith(
                    "[[SCENARIO_BUILDING_MODE]]"
            );

            if (scenarioMode) {
                question = question.replaceFirst(
                        "^\\[\\[SCENARIO_BUILDING_MODE\\]\\]\\s*",
                        ""
                );
            }

            // Haal instellingen op.
            DevSettings settings = settingsRepository
                    .findById("global")
                    .orElseGet(DevSettings::new);

            // Laad de systeemprompt.
            String systemPrompt = loadSystemPrompt()
                    + "\n\n=== PROJECTGEGEVENS ===\n"
                    // + loadProjectData()
                    + "\n=== EINDE PROJECTGEGEVENS ===";

            // Berichten voor Ollama.
            List<Map<String, Object>> messages = new ArrayList<>();

            messages.add(Map.of(
                    "role", "system",
                    "content", systemPrompt
            ));

            messages.add(Map.of(
                    "role", "user",
                    "content", question
            ));

            // Ollama-opties.
            Map<String, Object> options = new HashMap<>();

            options.put("num_ctx", NUM_CTX);
            options.put("num_predict",
                    settings.getMaxTokens() == null
                            ? NUM_PREDICT
                            : settings.getMaxTokens());

            options.put("temperature",
                    settings.getTemperature() == null
                            ? 0.2
                            : settings.getTemperature());

            options.put("top_p", 0.9);

            // Payload samenstellen.
            Map<String, Object> payload = new HashMap<>();

            payload.put("model", getConfiguredModel(settings));
            payload.put("messages", messages);
            payload.put("stream", streaming);
            payload.put("think", false);
            payload.put("options", options);

            // Kies de juiste tools.
            List<Map<String, Object>> tools = scenarioMode
                    ? ToolDefinitions.getScenarioBuildingTools()
                    : ToolDefinitions.getTools();

            payload.put("tools", tools);

            System.out.println("[AIService] Ollama request gestart");
            System.out.println("[AIService] Model: " + payload.get("model"));
            System.out.println("[AIService] Tools: " + tools.size());
            System.out.println("[AIService] Scenario mode: " + scenarioMode);
            System.out.println("[AIService] Streaming: " + streaming);

            // Maak verbinding met Ollama.
            WebClient client = builder
                    .baseUrl(getConfiguredUrl(settings))
                    .build();

            // NORMALE RESPONSE
            if (!streaming) {
                return client.post()
                        .uri("/api/chat")
                        .bodyValue(payload)
                        .retrieve()
                        .bodyToMono(Map.class)
                        .block(Duration.ofMinutes(30));
            }

            // STREAMING RESPONSE
            StringBuilder content = new StringBuilder();
            StringBuilder thinking = new StringBuilder();

            Map<String, Object> response = new HashMap<>();

            client.post()
                    .uri("/api/chat")
                    .bodyValue(payload)
                    .retrieve()
                    .bodyToFlux(Map.class)
                    .doOnNext(chunk -> {

                        Object messageValue = chunk.get("message");

                        if (messageValue instanceof Map) {
                            Map<?, ?> message = (Map<?, ?>) messageValue;

                            // Normale tekst.
                            Object text = message.get("content");

                            if (text instanceof String) {
                                content.append((String) text);

                                sendUpdate(
                                        onUpdate,
                                        "content",
                                        (String) text
                                );
                            }

                            // Thinking.
                            Object thought = message.get("thinking");

                            if (thought instanceof String) {
                                thinking.append((String) thought);

                                sendUpdate(
                                        onUpdate,
                                        "thinking",
                                        (String) thought
                                );
                            }

                            // Tool calls.
                            Object calls = message.get("tool_calls");

                            if (calls != null) {
                                response.put("tool_calls", calls);
                            }
                        }

                        // Bewaar de laatste Ollama-response.
                        if (Boolean.TRUE.equals(chunk.get("done"))) {
                            response.putAll(chunk);
                        }
                    })
                    .blockLast(Duration.ofMinutes(30));

            // Bouw de uiteindelijke response.
            Map<String, Object> finalMessage = new HashMap<>();

            finalMessage.put("content", content.toString());
            finalMessage.put("thinking", thinking.toString());

            if (response.containsKey("tool_calls")) {
                finalMessage.put(
                        "tool_calls",
                        response.get("tool_calls")
                );
            }

            response.put("message", finalMessage);

            System.out.println("[AIService] Ollama response ontvangen");

            Object toolCalls = finalMessage.get("tool_calls");

            int toolCallCount = toolCalls instanceof List
                    ? ((List<?>) toolCalls).size()
                    : 0;

            System.out.println(
                    "[AIService] Tool calls: " + toolCallCount
            );

            return response;

        } catch (Exception e) {

            System.err.println(
                    "[AIService] Ollama fout: " + e.getMessage()
            );

            throw new RuntimeException(
                    "Fout tijdens communicatie met Ollama: " + e.getMessage(),
                    e
            );
        }
    }

    // STREAMING UPDATE

    private void sendUpdate(
            Consumer<Map<String, Object>> callback,
            String type,
            String text) {

        if (callback == null) {
            return;
        }

        callback.accept(Map.of(
                "type", type,
                "text", text
        ));
    }

    // TEST OLLAMA VERBINDING

    public Map<String, Object> testConnection() {

        DevSettings settings = settingsRepository
                .findById("global")
                .orElseGet(DevSettings::new);

        String url = getConfiguredUrl(settings);

        Map response = builder
                .baseUrl(url)
                .build()
                .get()
                .uri("/api/tags")
                .retrieve()
                .bodyToMono(Map.class)
                .block(Duration.ofSeconds(8));

        if (response == null) {
            throw new RuntimeException(
                    "Ollama heeft geen response teruggegeven."
            );
        }

        return Map.of(
                "connected", true,
                "models", response.getOrDefault("models", List.of())
        );
    }

    // SYSTEEMPROMPT

    private String loadSystemPrompt() throws Exception {

        DevSettings settings = settingsRepository
                .findById("global")
                .orElseGet(DevSettings::new);

        // Gebruik de prompt uit de database als die bestaat.
        if (settings.getSystemPrompt() != null
                && !settings.getSystemPrompt().isBlank()) {

            return settings.getSystemPrompt();
        }

        // Anders gebruik de standaard prompt uit resources.
        Resource resource = resourceLoader.getResource(
                "classpath:Prompts/system-prompt.txt"
        );

        if (!resource.exists()) {
            return "Je bent een assistent voor een Digital Twin.";
        }

        try (var input = resource.getInputStream()) {
            return new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }
    }

    // PROJECTGEGEVENS

    private String loadProjectData() throws Exception {

        Resource resource = resourceLoader.getResource(
                "classpath:Prompts/project-data.txt"
        );

        if (!resource.exists()) {
            throw new IllegalStateException(
                    "project-data.txt kon niet worden gevonden."
            );
        }

        try (var input = resource.getInputStream()) {
            return new String(
                    input.readAllBytes(),
                    StandardCharsets.UTF_8
            );
        }
    }

    // CONFIGURATIE

    private String getConfiguredUrl(DevSettings settings) {

        return settings.getBaseUrl() == null
                || settings.getBaseUrl().isBlank()
                ? configuredUrl
                : settings.getBaseUrl();
    }

    private String getConfiguredModel(DevSettings settings) {

        return settings.getModel() == null
                || settings.getModel().isBlank()
                ? configuredModel
                : settings.getModel();
    }
}
