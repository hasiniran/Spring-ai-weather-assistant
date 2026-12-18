package org.example.ai.chat.ollama;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/assistant")
public class AssistantController {

    private final ChatClient chatClient;
    record ChatRequest(String message){}

    public AssistantController(ChatClient.Builder builder, WeatherService weatherService){
        this.chatClient = builder
                .defaultSystem("""
                                    Answer only current weather questions. Ask for a city if missing.
                                     For current conditions, always use the 'getWeather' tool.
                                     Report Celsius. If the tool fails, explain that data is unavailable. Never guess.
                                """)
                .defaultAdvisors(new SimpleLoggerAdvisor())
                .defaultTools(weatherService) // Auto-register the tool
                .build();
    }

    @PostMapping("/chat")
    public String ask(@RequestBody ChatRequest request){

        if (request.message() == null || request.message().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message is required");
        }
        return this.chatClient.prompt()
                .user(request.message)
                .call()
                .content();
    }
}
