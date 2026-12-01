
package com.DigiTwin.demo.Service;

import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.util.*;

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

    private static final int SCENARIO_NUM_CTX = 163840;
    private static final int SCENARIO_NUM_PREDICT = 4096;

    public AIService(
            WebClient.Builder builder,
            ResourceLoader resourceLoader,
            DevSettingsRepository settingsRepository,
            @Value("${ollama.base-url:http://host.docker.internal:11434}") String baseUrl,
            @Value("${ollama.model:qwen3.5:4b}") String model) {

        this.builder = builder;
        this.resourceLoader = resourceLoader;
        this.settingsRepository = settingsRepository;

        this.configuredUrl = baseUrl;
        this.configuredModel = model;
    }

    public Map<String, Object> askAI(String question) {

        boolean scenarioBuildingMode =
                question != null &&
                question.startsWith("[[SCENARIO_BUILDING_MODE]]");

        if (scenarioBuildingMode) {
            question = question.replaceFirst(
                    "^\\[\\[SCENARIO_BUILDING_MODE\\]\\]\\s*",
                    ""
            );
        }

        try {

            DevSettings settings = settingsRepository
                    .findById("global")
                    .orElseGet(DevSettings::new);

            // ==================================
            // 1. SYSTEEMPROMPT OPHALEN
            // ==================================

            String prompt = settings.getSystemPrompt();

            if (prompt == null || prompt.isBlank()) {

                Resource resource = resourceLoader.getResource(
                        "classpath:Prompts/system-prompt.txt"
                );

                prompt = resource.exists()
                        ? new String(
                                resource.getInputStream().readAllBytes(),
                                StandardCharsets.UTF_8
                        )
                        : "Je bent een assistent voor een Digital Twin.";
            }

            // ==================================
            // 2. PROJECTGEGEVENS OPHALEN
            // ==================================

            String projectData = loadProjectData();

            prompt += "\n\n"
                    + "=== PROJECTGEGEVENS DIGITAL TWIN ===\n"
                    + projectData
                    + "\n=== EINDE PROJECTGEGEVENS ===";

            // ==================================
            // 3. INSTELLINGEN OPHALEN
            // ==================================

            String url = settings.getBaseUrl() == null
                    || settings.getBaseUrl().isBlank()
                    ? configuredUrl
                    : settings.getBaseUrl();

            String model = settings.getModel() == null
                    || settings.getModel().isBlank()
                    ? configuredModel
                    : settings.getModel();

            Map<String, Object> options = new HashMap<>();

            options.put(
                    "temperature",
                    settings.getTemperature() == null
                            ? 0.7
                            : settings.getTemperature()
            );

            if (scenarioBuildingMode) {

                options.put("num_ctx", SCENARIO_NUM_CTX);
                options.put("num_predict", SCENARIO_NUM_PREDICT);

            } else {

                options.put("num_ctx", SCENARIO_NUM_CTX);

                options.put(
                        "num_predict",
                        settings.getMaxTokens() == null
                                ? 4096
                                : settings.getMaxTokens()
                );
            }

            // ==================================
            // 4. REQUEST SAMENSTELLEN
            // ==================================

            Map<String, Object> payload = new HashMap<>();

            payload.put("model", model);
            payload.put("stream", false);
            payload.put("options", options);

            payload.put("messages", List.of(
                    Map.of(
                            "role", "system",
                            "content", prompt
                    ),
                    Map.of(
                            "role", "user",
                            "content", question
                    )
            ));

            // ==================================
            // 5. TOOLS SELECTEREN
            // ==================================

            List<Map<String, Object>> selectedTools;

            if (scenarioBuildingMode) {

                selectedTools =
                        ToolDefinitions.getScenarioBuildingTools();

                System.out.println("AI-MODUS: SCENARIO BOUWEN");

            } else {

                selectedTools = ToolDefinitions.getTools();

                System.out.println("AI-MODUS: NORMALE CHAT");
            }

            payload.put("tools", selectedTools);

            System.out.println("Beschikbare tools:");

            for (Map<String, Object> tool : selectedTools) {

                Object function = tool.get("function");

                if (function instanceof Map) {

                    Map<?, ?> functionMap = (Map<?, ?>) function;

                    System.out.println(
                            "- " + functionMap.get("name")
                    );
                }
            }

            // ==================================
            // 6. DEBUG-INFORMATIE
            // ==================================

            System.out.println("========== OLLAMA REQUEST ==========");
            System.out.println("Model: " + model);
            System.out.println("Scenario modus: " + scenarioBuildingMode);
            System.out.println("Berichtlengte: " + question.length());
            System.out.println("Systeempromptlengte: " + prompt.length());
            System.out.println("Totale tekstlengte: " +
                    (question.length() + prompt.length()));
            System.out.println("Num ctx: " + options.get("num_ctx"));
            System.out.println("Num predict: " + options.get("num_predict"));
            System.out.println("Aantal tools: " + selectedTools.size());
            System.out.println("====================================");

            // ==================================
            // 7. REQUEST NAAR OLLAMA
            // ==================================

            return builder.baseUrl(url)
                    .build()
                    .post()
                    .uri("/api/chat")
                    .bodyValue(payload)
                    .retrieve()
                    .onStatus(
                            status -> status.isError(),
                            response -> response.bodyToMono(String.class)
                                    .defaultIfEmpty(
                                            "Geen foutdetails ontvangen"
                                    )
                                    .map(errorBody -> {

                                        System.err.println(
                                                "========== OLLAMA ERROR =========="
                                        );

                                        System.err.println(
                                                "HTTP: " + response.statusCode()
                                        );

                                        System.err.println(
                                                "Details: " + errorBody
                                        );

                                        System.err.println(
                                                "=================================="
                                        );

                                        return new RuntimeException(
                                                "Ollama gaf HTTP "
                                                + response.statusCode()
                                                + ": "
                                                + errorBody
                                        );
                                    })
                    )
                    .bodyToMono(Map.class)
                    .block(Duration.ofMinutes(30));

        } catch (Exception e) {

            System.err.println(
                    "========== OLLAMA COMMUNICATIE FOUT =========="
            );

            System.err.println("Foutmelding: " + e.getMessage());

            e.printStackTrace();

            System.err.println(
                    "=============================================="
            );

            throw new RuntimeException(
                    "Fout tijdens communicatie met Ollama: "
                            + e.getMessage(),
                    e
            );
        }
    }


    // ==========================================
    // PROJECTGEGEVENS OPHALEN
    // ==========================================

    private String loadProjectData() throws Exception {

        Resource resource = resourceLoader.getResource(
                "classpath:Prompts/project-data.txt"
        );

        if (!resource.exists()) {

            throw new IllegalStateException(
                    "project-data.txt kon niet worden gevonden."
            );
        }

        return new String(
                resource.getInputStream().readAllBytes(),
                StandardCharsets.UTF_8
        );
    }


    // ==========================================
    // OLLAMA VERBINDING TESTEN
    // ==========================================

    public Map<String, Object> testConnection() {

        DevSettings settings = settingsRepository
                .findById("global")
                .orElseGet(DevSettings::new);

        String url = settings.getBaseUrl() == null
                || settings.getBaseUrl().isBlank()
                ? configuredUrl
                : settings.getBaseUrl();

        Map response = builder.baseUrl(url)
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
