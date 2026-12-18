package org.example.ai.chat.ollama;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;

@Service
public class WeatherService {

    private static final Logger log = LoggerFactory.getLogger(WeatherService.class);

    private final RestClient weatherClient = RestClient.create("https://api.open-meteo.com/v1");
    private final RestClient geoClient = RestClient.create("https://geocoding-api.open-meteo.com/v1");

    public record WeatherResponse(Current current, String error) {
        public record Current(Double temperature_2m, String time) {}
    }

    public record GeoResponse(List<GeoResult> results) {
        public record GeoResult(double latitude, double longitude, String name) {}
    }

    @Tool(description = "Fetches current weather information for a given city.")
    public WeatherResponse getWeather(
            @ToolParam(description = "The city name, e.g. Atlanta, GA") String city) {
        if (city == null || city.isBlank()) {
            return new WeatherResponse(null, "City is required");
        }
        try {
            log.info("SRE Trace: Geocoding city {}", city);
            var geoResponse = geoClient.get()
                    .uri("/search?name={name}&count=1&language=en&format=json", city)
                    .retrieve()
                    .body(GeoResponse.class);

            if (geoResponse == null || geoResponse.results() == null || geoResponse.results().isEmpty()) {
                return new WeatherResponse(null, "City not found: " + city);
            }

            var coordinates = geoResponse.results().get(0);
            double lat = coordinates.latitude();
            double lon = coordinates.longitude();

            log.info("SRE Trace: Fetching weather data for {}, {}", lat, lon);
            var response = weatherClient.get()
                    .uri("/forecast?latitude={lat}&longitude={lon}&current=temperature_2m", lat, lon)
                    .retrieve()
                    .body(WeatherResponse.class);

            return response != null && response.current() != null && response.current().temperature_2m() != null
                    ? response
                    : new WeatherResponse(null, "Empty weather response for " + city);

        } catch (Exception e) {
            log.error("Failed to fetch weather for {}", city, e);
            return new WeatherResponse(null, "Weather service unavailable");
        }
    }
}
