package org.example.ai.chat.ollama;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssistantTest {
    @Test
    void missingCityReturnsAnError() {
        var service = new WeatherService();
        assertEquals("City is required", service.getWeather(null).error());
        assertNull(service.getWeather(" ").current());
    }

    @Test
    void rejectsEmptyMessagesBeforeCallingOllama() {
        var builder = mock(ChatClient.Builder.class, RETURNS_SELF);
        var client = mock(ChatClient.class);
        when(builder.build()).thenReturn(client);
        var controller = new AssistantController(builder, new WeatherService());
        for (String value : new String[]{null, "  "}) {
            var error = assertThrows(ResponseStatusException.class,
                    () -> controller.ask(new AssistantController.ChatRequest(value)));
            assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        }
        verifyNoInteractions(client);
    }
}
