
package com.DigiTwin.demo.Service;

import java.time.Duration;
import java.nio.charset.StandardCharsets;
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
            boolean scenarioMode = question.startsWith(
                    "[[SCENARIO_BUILDING_MODE]]"
            );

            if (scenarioMode) {
                question = question.replaceFirst(
                        "^\\[\\[SCENARIO_BUILDING_MODE\\]\\]\\s*",
                        ""
                );
            }

            DevSettings settings = settingsRepository
                    .findById("global")
                    .orElseGet(DevSettings::new);

            String systemPrompt = loadSystemPrompt()
                    + "\n\n=== PROJECTGEGEVENS ===\n"
                   // + loadProjectData()
                    + "\n=== EINDE PROJECTGEGEVENS ===";

            List<Map<String, Object>> messages = new ArrayList<>();

            messages.add(Map.of(
                    "role", "system",
                    "content", systemPrompt
            ));

            messages.add(Map.of(
                    "role", "user",
                    "content", question
            ));

            Map<String, Object> options = new HashMap<>();
            options.put("num_ctx", NUM_CTX);
            options.put("num_predict", NUM_PREDICT);
            options.put("temperature", 0.2);
            options.put("top_p", 0.9);

            Map<String, Object> payload = new HashMap<>();
            payload.put("model", getConfiguredModel(settings));
            payload.put("messages", messages);
            payload.put("stream", streaming);
            payload.put("think", false);
            payload.put("options", options);

            List<Map<String, Object>> tools = scenarioMode
                    ? ToolDefinitions.getScenarioBuildingTools()
                    : ToolDefinitions.getTools();

            payload.put("tools", tools);

            System.out.println("[AIService] Ollama request gestart");
            System.out.println("[AIService] Model: " + payload.get("model"));
            System.out.println("[AIService] Tools: " + tools.size());
            System.out.println("[AIService] Streaming: " + streaming);

            WebClient client = builder
                    .baseUrl(getConfiguredUrl(settings))
                    .build();

            if (!streaming) {
                return client.post()
                        .uri("/api/chat")
                        .bodyValue(payload)
                        .retrieve()
                        .bodyToMono(Map.class)
                        .block(Duration.ofMinutes(30));
            }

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

                            Object text = message.get("content");
                            if (text instanceof String) {
                                content.append((String) text);
                                sendUpdate(onUpdate, "content", (String) text);
                            }

                            Object thought = message.get("thinking");
                            if (thought instanceof String) {
                                thinking.append((String) thought);
                                sendUpdate(onUpdate, "thinking", (String) thought);
                            }

                            Object calls = message.get("tool_calls");
                            if (calls != null) {
                                response.put("tool_calls", calls);
                            }
                        }

                        if (Boolean.TRUE.equals(chunk.get("done"))) {
                            response.putAll(chunk);
                        }
                    })
                    .blockLast(Duration.ofMinutes(30));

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
            System.out.println("[AIService] Tool calls: "
                    + (finalMessage.containsKey("tool_calls")
                    ? ((List<?>) finalMessage.get("tool_calls")).size()
                    : 0));

            return response;

        } catch (Exception e) {
            System.err.println("[AIService] Ollama fout: " + e.getMessage());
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

    // SYSTEEMPROMPT

    private String loadSystemPrompt() throws Exception {

        DevSettings settings = settingsRepository
                .findById("global")
                .orElseGet(DevSettings::new);

        if (settings.getSystemPrompt() != null
                && !settings.getSystemPrompt().isBlank()) {
            return settings.getSystemPrompt();
        }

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

    // VERBINDING TESTEN

    public Map<String, Object> testConnection() {

        DevSettings settings = settingsRepository
                .findById("global")
                .orElseGet(DevSettings::new);

        Map response = builder
                .baseUrl(getConfiguredUrl(settings))
                .build()
                .get()
                .uri("/api/tags")
                .retrieve()
                .bodyToMono(Map.class)
                .block(Duration.ofSeconds(8));

        return Map.of(
                "connected", true,
                "models", response.getOrDefault("models", List.of())
        );
    }
}
