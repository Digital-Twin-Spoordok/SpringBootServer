
package com.DigiTwin.demo.Controller;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.DigiTwin.demo.Service.AIService;
import com.DigiTwin.demo.Service.ToolExecutor;

@CrossOrigin(origins = {
        "http://127.0.0.1:5500",
        "http://localhost:5500"
})
@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final AIService aiService;
    private final ToolExecutor toolExecutor;

    public AssistantController(
            AIService aiService,
            ToolExecutor toolExecutor) {

        this.aiService = aiService;
        this.toolExecutor = toolExecutor;
    }

    // =====================================================
    // BESTAANDE NORMALE CHAT
    // =====================================================

    @PostMapping("/chat")
    public Map<String, Object> chat(
            @RequestBody ChatRequest request) {

        validateRequest(request);

        try {
            Map<String, Object> aiResponse =
                    aiService.askAI(request.message.trim());

            if (aiResponse == null) {
                throw new IllegalStateException(
                        "Ollama gaf geen response."
                );
            }

            System.out.println("========== OLLAMA RESPONSE ==========");
            System.out.println(aiResponse);
            System.out.println("=====================================");

            List<Map<String, Object>> actions =
                    toolExecutor.processToolCalls(aiResponse);

            System.out.println("========== PROCESSED ACTIONS ==========");
            System.out.println(actions);
            System.out.println("=======================================");

            return createFrontendResponse(aiResponse, actions);

        } catch (Exception ex) {
            System.err.println("========== AI VERWERKINGSFOUT ==========");
            ex.printStackTrace();
            System.err.println("========================================");

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI-verwerking mislukt: " + ex.getMessage(),
                    ex
            );
        }
    }

    // =====================================================
    // NIEUWE STREAMING CHAT
    // =====================================================

    @PostMapping(
            value = "/chat/stream",
            produces = "text/event-stream"
    )
    public SseEmitter chatStream(
            @RequestBody ChatRequest request) {

        validateRequest(request);

        /*
         * 30 minuten timeout.
         * Dit voorkomt dat lange scenario-generaties voortijdig stoppen.
         */
        final SseEmitter emitter = new SseEmitter(1800000L);

        /*
         * Wanneer de browser de verbinding verbreekt, stoppen we niet
         * automatisch de AI-generatie. We stoppen alleen met verzenden
         * naar de gesloten browser.
         */
        final AtomicBoolean connected = new AtomicBoolean(true);

        emitter.onCompletion(() -> connected.set(false));
        emitter.onTimeout(() -> connected.set(false));
        emitter.onError(error -> connected.set(false));

        CompletableFuture.runAsync(() -> {

            try {
                sendEventIfConnected(
                        emitter,
                        connected,
                        "status",
                        Map.of(
                                "message",
                                "Verbinding met Ollama gestart."
                        )
                );

                // -----------------------------------------
                // 1. AI STREAMEN
                // -----------------------------------------

                Map<String, Object> aiResponse =
                        aiService.askAIStreaming(
                                request.message.trim(),
                                update -> sendEventIfConnected(
                                        emitter,
                                        connected,
                                        "update",
                                        update
                                )
                        );

                if (aiResponse == null) {
                    throw new IllegalStateException(
                            "Ollama gaf geen response."
                    );
                }

                // -----------------------------------------
                // 2. TOOL CALLS VERWERKEN
                // -----------------------------------------

                sendEventIfConnected(
                        emitter,
                        connected,
                        "status",
                        Map.of(
                                "message",
                                "AI-generatie voltooid. Tool calls worden verwerkt."
                        )
                );

                List<Map<String, Object>> actions =
                        toolExecutor.processToolCalls(aiResponse);

                System.out.println("========== PROCESSED ACTIONS ==========");
                System.out.println(actions);
                System.out.println("=======================================");

                // -----------------------------------------
                // 3. RESPONSE OPBOUWEN
                // -----------------------------------------

                Map<String, Object> frontendResponse =
                        createFrontendResponse(aiResponse, actions);

                // -----------------------------------------
                // 4. DEFINITIEVE RESPONSE VERSTUREN
                // -----------------------------------------

                sendEventIfConnected(
                        emitter,
                        connected,
                        "complete",
                        frontendResponse
                );

                if (connected.get()) {
                    emitter.complete();
                }

            } catch (Exception ex) {

                System.err.println(
                        "========== AI STREAMING VERWERKINGSFOUT =========="
                );

                ex.printStackTrace();

                System.err.println(
                        "==================================================="
                );

                Map<String, Object> errorData =
                        new HashMap<String, Object>();

                errorData.put(
                        "message",
                        ex.getMessage() == null
                                ? "Onbekende AI-fout."
                                : ex.getMessage()
                );

                sendEventIfConnected(
                        emitter,
                        connected,
                        "error",
                        errorData
                );

                if (connected.get()) {
                    emitter.complete();
                }
            }
        });

        return emitter;
    }

    // =====================================================
    // FRONTEND RESPONSE OPBOUWEN
    // =====================================================

    private Map<String, Object> createFrontendResponse(
            Map<String, Object> aiResponse,
            List<Map<String, Object>> actions) {

        String answer = "";
        String thinking = "";

        Object toolCalls = null;

        Object messageValue = aiResponse.get("message");

        if (messageValue instanceof Map) {
            Map<?, ?> message = (Map<?, ?>) messageValue;

            Object contentValue = message.get("content");
            Object thinkingValue = message.get("thinking");

            toolCalls = message.get("tool_calls");

            if (contentValue instanceof String) {
                answer = ((String) contentValue).trim();
            }

            if (thinkingValue instanceof String) {
                thinking = ((String) thinkingValue).trim();
            }
        }

        /*
         * Een tool-call response bevat soms geen gewone tekst.
         * In dat geval tonen we een bevestiging.
         */
        if (answer.isEmpty() && actions != null && !actions.isEmpty()) {
            answer = "Ik heb de opdracht uitgevoerd!";
        }

        Map<String, Object> result =
                new HashMap<String, Object>();

        result.put("answer", answer);
        result.put("thinking", thinking);
        result.put("actions", actions == null
                ? List.of()
                : actions);
        result.put("ToolCalls", toolCalls);
        result.put("model", "ollama");

        return result;
    }

    // =====================================================
    // SSE EVENT VERSTUREN
    // =====================================================

    private void sendEventIfConnected(
            SseEmitter emitter,
            AtomicBoolean connected,
            String eventName,
            Object data) {

        if (!connected.get()) {
            return;
        }

        try {
            emitter.send(
                    SseEmitter.event()
                            .name(eventName)
                            .data(data)
            );

        } catch (IOException ex) {
            connected.set(false);

            System.err.println(
                    "SSE-verbinding met frontend is verbroken."
            );

        } catch (IllegalStateException ex) {
            connected.set(false);

            System.err.println(
                    "SSE-emitter is niet meer beschikbaar."
            );
        }
    }

    // =====================================================
    // REQUEST VALIDEREN
    // =====================================================

    private void validateRequest(ChatRequest request) {

        if (request == null
                || request.message == null
                || request.message.trim().isEmpty()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Bericht mag niet leeg zijn."
            );
        }

        if (request.message.length() > 400000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Bericht mag maximaal 400.000 tekens bevatten."
            );
        }
    }

    // =====================================================
    // REQUEST MODEL
    // =====================================================

    public static class ChatRequest {
        public String message;
    }
}
