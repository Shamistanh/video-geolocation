# Video Geolocation (Spring Boot + Spring AI)

Upload an MP4 video and the app estimates where it was recorded:

1. The MP4 is uploaded to `POST /api/videos/analyze`.
2. FFmpeg extracts one frame every 2 seconds (`fps=1/2`), scaled down to a max width of 1024px.
3. The frames are sent as **image inputs** to a multimodal model through Spring AI `ChatClient`.
   Long videos are sampled evenly down to `app.ai.max-frames` (default 30).
4. The model returns structured JSON (`LocationAnalysis`): country, city, area, description,
   coordinates (only with reliable evidence), confidence, explanation, plus the evidence it saw
   (architecture, street signs, business names, landmarks, other clues, alternatives).
5. The page shows the result and frame previews, plus a Google Maps marker when coordinates are present.

The server also drops coordinates that are out of range, at 0,0, or reported with
LOW/NONE confidence, so the map is not shown for guesses.

## Tech stack

Java 21 · Spring Boot 3.5 · Spring AI 1.1 · Thymeleaf · FFmpeg (CLI) · Google Maps JavaScript API · Gradle.
Storage is in memory: frames of the last 10 jobs are kept for previews.

```
src/main/java/com/example/geolocation
├── VideoGeolocationApplication.java
├── config/      AppProperties (app.*), AiConfig (ChatClient + system prompt), AnthropicConfig
├── controller/  PageController (GET /), VideoAnalysisController (REST API)
├── service/     VideoAnalysisService (workflow + in-memory store),
│                FrameExtractionService (FFmpeg), GeolocationAiService (Spring AI)
└── dto/         LocationAnalysis, AnalysisResponse, ExtractedFrame, ErrorResponse
src/main/resources
├── application.properties
├── templates/index.html
└── static/app.js, style.css
```

## Prerequisites

1. **JDK 21** (`java -version`). The build uses a Gradle toolchain for Java 21.
2. **FFmpeg** on your PATH (`ffmpeg -version`).
   - Windows: `winget install Gyan.FFmpeg` (then open a new terminal), or download it from
     https://www.gyan.dev/ffmpeg/builds/ and set `FFMPEG_PATH` to the full path of `ffmpeg.exe`.
   - macOS: `brew install ffmpeg` · Ubuntu: `sudo apt install ffmpeg`
3. **An API key for a model that accepts images.** Not every LLM can read images. These work:

| `AI_PROVIDER`  | Key env var         | Default model (override with)                        |
|----------------|---------------------|------------------------------------------------------|
| `google-genai` (default) | `GEMINI_API_KEY`    | `gemini-3.5-flash-lite` (`GEMINI_MODEL`)  |
| `openai`       | `OPENAI_API_KEY`    | `gpt-4o` (`OPENAI_MODEL`)                            |
| `anthropic`    | `ANTHROPIC_API_KEY` | `claude-opus-5-5` (`ANTHROPIC_MODEL`)                |

   For harder videos, a larger model (for example a non-lite Gemini model) usually reads signs better.

4. **Optional: a Google Maps JavaScript API key** (`GOOGLE_MAPS_API_KEY`). In Google Cloud Console,
   enable "Maps JavaScript API" and create a key restricted to `http://localhost:8080/*`.
   Without a key the app still works and simply hides the map. The marker uses
   `AdvancedMarkerElement` with Google's `DEMO_MAP_ID`; set `GOOGLE_MAPS_MAP_ID` to use your own Map ID.

## Run locally

PowerShell (Windows):

```powershell
cd video-geolocation
$env:GEMINI_API_KEY = "your-gemini-key"
$env:GOOGLE_MAPS_API_KEY = "your-maps-key"     # optional
# $env:FFMPEG_PATH = "C:\ffmpeg\bin\ffmpeg.exe" # only if ffmpeg is not on PATH
.\gradlew.bat bootRun
```

bash (macOS/Linux):

```bash
export GEMINI_API_KEY=your-gemini-key
export GOOGLE_MAPS_API_KEY=your-maps-key   # optional
./gradlew bootRun
```

Open http://localhost:8080, choose an MP4 file and click **Analyse video**.

To use another provider:

```powershell
$env:AI_PROVIDER = "openai";    $env:OPENAI_API_KEY = "..."
$env:AI_PROVIDER = "anthropic"; $env:ANTHROPIC_API_KEY = "..."
```

Build a runnable jar: `./gradlew build` → `java -jar build/libs/video-geolocation-0.0.1-SNAPSHOT.jar`.

## REST API

```bash
curl -H "Accept-Language: en" -F "file=@my-video.mp4;type=video/mp4" http://localhost:8080/api/videos/analyze
```

Response (shortened):

```json
{
  "analysis": {
    "country": "…", "city": "…", "possibleArea": "…", "locationDescription": "…",
    "latitude": null, "longitude": null,
    "confidence": "MEDIUM",
    "explanation": "…",
    "architecturalCharacteristics": [], "streetSigns": [], "businessNames": [],
    "landmarks": [], "otherClues": [], "alternativeLocations": []
  },
  "processingMillis": 18342
}
```

Errors return `{"error": "..."}` with HTTP 422 (bad file, FFmpeg or AI failure) or 413 (file over 200 MB).
The endpoint requires an `Accept-Language` header (browsers send it automatically; add
`-H "Accept-Language: en"` when using curl). Frame previews on the page are captured in the browser.

## Configuration (`application.properties`)

| Property | Default | Meaning |
|---|---|---|
| `spring.ai.model.chat` | `${AI_PROVIDER:google-genai}` | Which chat model provider is active |
| `app.ffmpeg.path` | `${FFMPEG_PATH:ffmpeg}` | FFmpeg executable |
| `app.ffmpeg.frame-interval-seconds` | `2` | One frame every N seconds |
| `app.ffmpeg.max-frame-width` | `1024` | Downscale width (lower = cheaper) |
| `app.ffmpeg.timeout-seconds` | `300` | Kill FFmpeg after this |
| `app.ai.max-frames` | `30` | Max frames sent to the model per video |
| `spring.servlet.multipart.max-file-size` | `200MB` | Upload limit |

## Notes

- The analysis request is synchronous; the browser shows a spinner while waiting. A long video
  with 30 frames can take 30–90 seconds depending on the model.
- With `anthropic`, `AnthropicConfig` replaces the auto-configured model because Spring AI 1.1
  always sends a default `temperature`, which current Claude models reject.
- Never commit API keys; pass them as environment variables.
