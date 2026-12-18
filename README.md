# Tutorial: Building a Resilient Weather Assistant with Spring AI and Ollama

This sample demonstrates how to integrate existing Java services as **Tools** into an AI-powered assistant using **Spring AI 2.x** and local **Ollama** models.

### 🎯 Project Goal

The objective is to move beyond simple chat interactions and build a Weather Assistant that can:

* **Understand Intent:** Recognize when a user is asking for weather data.
* **Tool Chaining:** Dynamically resolve a city name to coordinates (Geocoding) and then fetch real-time weather.
* **Resilience:** Handle API failures gracefully using SRE-inspired error handling and an explicit error field.
* **Guardrails:** Use system prompts to prevent the AI from discussing non-weather topics.

### 🏗️ Architecture & Flow

This project bridges the gap between natural language and structured API calls.

1. **User Prompt:** `"What is the weather in Atlanta?"`
2. **Model Analysis:** The LLM (Llama 3.2) identifies the `getWeather` tool is needed and extracts `"Atlanta"` as the `city` parameter.
3. **Java Execution:** Spring AI invokes the `@Tool`-annotated method on `WeatherService`.
   * **Phase A:** Call the Open-Meteo Geocoding API to get latitude and longitude.
   * **Phase B:** Call the Open-Meteo Forecast API for real-time temperature (`current=temperature_2m`).
4. **Synthesis:** The LLM receives the structured `WeatherResponse` (or error field) and formats a human-friendly response.

```mermaid
sequenceDiagram
    actor User
    participant API as AssistantController<br/>(ChatClient + SimpleLoggerAdvisor)
    participant LLM as Ollama<br/>(llama3.2:3b)
    participant Tool as WeatherService<br/>(@Tool getWeather)
    participant Geo as Open-Meteo<br/>Geocoding API
    participant Weather as Open-Meteo<br/>Forecast API

    User->>API: POST /api/assistant/chat<br/>"What is the weather in Atlanta?"
    API->>LLM: Prompt + getWeather tool schema
    LLM-->>API: ToolCall: getWeather(city="Atlanta")
    API->>Tool: Execute getWeather("Atlanta")
    Tool->>Geo: GET /v1/search?name=Atlanta&count=1
    Geo-->>Tool: latitude, longitude, name
    Tool->>Weather: GET /v1/forecast?latitude=...&longitude=...&current=temperature_2m
    Weather-->>Tool: current.temperature_2m, current.time
    Tool-->>API: WeatherResponse(current, error=null)
    API->>LLM: ToolResponseMessage with live data
    LLM-->>API: Natural language summary
    API-->>User: Human-friendly weather response
```


### 🛠️ Prerequisites

* **Java 21 (LTS)**
* **Ollama** installed and running locally.
* **Model:** This tutorial requires a model with reliable tool-calling capabilities:
  ```bash
  ollama run llama3.2:3b
  ```
  *(Note: 1B models may fail to correctly trigger tool calls or extract parameters.)*

### 🚀 Getting Started

1. **Configure the Application**
   Ensure your `application.properties` points to your local Ollama instance and uses the model below:
   ```properties
   spring.ai.ollama.base-url=http://localhost:11434
   spring.ai.ollama.chat.options.model=llama3.2:3b
   # Optional for local debugging only. May log prompts and responses.
   # logging.level.org.springframework.ai.chat.client.advisor=DEBUG
   ```

2. **Run the Application**
   Navigate to the module directory and run:
   ```bash
   ./mvnw spring-boot:run
   ```

3. **Test with Postman or `curl`**
   Endpoint: `POST http://localhost:8080/api/assistant/chat`

   #### Scenario A: In-Domain (Success)
   ```json
   { "message": "What is the weather in Atlanta?" }
   ```
   *Expected: Natural language response with real temperature.*

   #### Scenario B: Out-of-Domain (Guardrail Test)
   ```json
   { "message": "Who won the last Super Bowl?" }
   ```
   *Expected: Polite refusal to answer non-weather questions.*

   **Using `curl` (macOS / Linux / Git Bash):**
   ```bash
   curl -X POST http://localhost:8080/api/assistant/chat \
     -H "Content-Type: application/json" \
     -d '{"message": "What is the weather in Atlanta?"}'
   ```

   **Using `curl` (Windows Command Prompt / `cmd.exe`):**
   ```cmd
   curl -X POST http://localhost:8080/api/assistant/chat -H "Content-Type: application/json" -d "{\"message\":\"What is the weather in Atlanta?\"}"
   ```

### 🔍 SRE & Observability

This sample includes `SimpleLoggerAdvisor` and SLF4J logging in `WeatherService`. Watch your IntelliJ console to see the "hidden" work of the AI:

* **Request:** See the prompt and `getWeather` tool schema sent to the LLM.
* **Tool Call:** Watch the LLM invoke `getWeather` with extracted JSON arguments (`{"city":"Atlanta"}`).
* **Response:** Observe how the raw Java `WeatherResponse` is integrated back into the chat.

### Key Code Highlights

* **Annotation-Driven Tools (`@Tool` & `@ToolParam`):** Instead of functional `@Bean` wrappers, the tool is defined directly as a `@Tool` method inside a `@Service` (`WeatherService`) and registered via `.defaultTools(weatherService)`.
* **Flat Parameters:** Passing `@ToolParam String city` directly matches the flat JSON object emitted by local LLMs (`{"city": "Atlanta"}`), avoiding nested deserialization failures.
* **Records as Contracts:** Using Java Records for `WeatherResponse` and `GeoResponse` provides immutable, clean data schemas for the AI.
* **Graceful Degradation:** The tool includes a `try-catch` block that returns an explicit `error` field in `WeatherResponse` instead of crashing the request or returning a misleading `0.0` temperature.

### Troubleshooting & Common Pitfalls

You may encounter issues due to the nature of local LLMs and evolving Spring AI APIs. Below are the most common speed bumps and how to fix them.

##### 1. AI Responds with JSON Text

**Issue:** Instead of a natural language weather report, your response shows raw JSON like `{"name": "getWeather", "parameters": {"city": "Atlanta"}}`.

**Cause:** The LLM is "hallucinating" the tool call as a text response instead of triggering the actual tool-calling metadata. This is common with smaller models like Llama 3.2:1b.

**Solution:**
* **Upgrade Your Model:** Switch to a minimum of `llama3.2:3b` or `llama3.1:8b`. These larger models have better reasoning capabilities to correctly populate the `tool_calls` array.
* **Refine the System Prompt:** Be explicit in your instructions. Example: `"IMPORTANT: You MUST NOT output JSON yourself. You MUST trigger the tool 'getWeather' when a city is mentioned."`

##### 2. The "Null Parameter" / `NullPointerException` Mystery

**Issue:** Your logs show the tool received `null` for the request object or city parameter (e.g., `Cannot invoke "...WeatherRequest.city()" because "request" is null`).

**Cause:** When a `@Tool` method wraps its argument in a record (e.g., `getWeather(WeatherRequest request)`), Spring AI expects nested JSON (`{"request": {"city": "Atlanta"}}`). Most LLMs send flatter JSON (`{"city": "Atlanta"}`), causing parameter binding to fail.

**Solution:**
* **Flatten the Method Signature:** Pass `String city` directly instead of a wrapper record.
* **Add Parameter Metadata:** Annotate the argument with `@ToolParam(description = "The city name, e.g. Atlanta, GA")` so the LLM knows exactly what to extract.

##### 3. Compilation Error: `cannot find symbol` (`defaultToolNames` / `defaultFunctions` / `toolNames`)

**Issue:** Maven fails with a `cannot find symbol` error for `defaultToolNames`, `toolNames`, or `defaultFunctions` on `ChatClient.Builder`.

**Cause:** Spring AI's tool-registration API changed across major versions:
* **1.0.0-M5:** `.defaultFunctions("beanName")`
* **1.0.0-M6 – 1.x:** `.defaultToolNames("beanName")`
* **2.x:** `.defaultTools(toolBean)` (with `@Tool`-annotated methods)

**Solution:**
Check your `spring-ai.version` in `pom.xml`. On Spring AI 2.x, register your `@Service` bean directly with `.defaultTools(weatherService)` instead of passing a string bean name.
