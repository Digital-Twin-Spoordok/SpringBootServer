package com.DigiTwin.demo.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class PromptService {
    private final Path prompt;
    private final Path defaultPrompt;

    public PromptService(@Value("${app.prompt-dir:src/main/resources/Prompts}") String dir) {
        this.prompt = Path.of(dir, "system-prompt.txt");
        this.defaultPrompt = Path.of(dir, "system-prompt-default.txt");
    }

    public String get() throws IOException { return Files.readString(prompt); }

    public String save(String text) throws IOException {
        Files.writeString(prompt, text);
        return text;
    }

    public String reset() throws IOException {
        Files.copy(defaultPrompt, prompt, StandardCopyOption.REPLACE_EXISTING);
        return get();
    }
}