package ai.twinkle.android;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.util.Xml;
import android.text.util.Linkify;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.text.method.LinkMovementMethod;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.SAXParserFactory;

public final class MainActivity extends Activity {
    private static final int REQUEST_VOICE = 20;
    private static final int REQUEST_FILE = 21;
    private static final int REQUEST_MIC_PERMISSION = 22;
    private static final int MAX_FILE_BYTES = 1_500_000;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<ChatEntry> history = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable wakeRestart = this::startWakeListening;
    private SecureStore store;
    private LinearLayout root, transcript, composer;
    private ScrollView scroll;
    private EditText messageInput;
    private TextView status;
    private TextToSpeech speech;
    private SpeechRecognizer wakeRecognizer;
    private Button wakeButton;
    private Uri pendingImage;
    private boolean activityVisible, wakeListening, wakeAfterPermission, speechAfterPermission;
    private boolean dark;
    private int background, panel, foreground, accent;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        store = new SecureStore(this);
        dark = store.getBoolean("dark", true);
        speech = new TextToSpeech(this, result -> {
            if (result == TextToSpeech.SUCCESS) setSpeechVoice(Locale.US);
        });
        drawApp();
    }

    private void drawApp() {
        background = dark ? Color.rgb(6, 12, 25) : Color.rgb(241, 247, 252);
        panel = dark ? Color.rgb(12, 24, 43) : Color.WHITE;
        foreground = dark ? Color.rgb(222, 239, 250) : Color.rgb(20, 38, 57);
        accent = dark ? Color.rgb(70, 203, 255) : Color.rgb(0, 112, 184);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(12));
        root.setBackgroundColor(background);
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("TWINKLE", 21, true);
        title.setTextColor(accent);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button theme = button(dark ? "☼" : "☾");
        theme.setOnClickListener(v -> {
            dark = !dark;
            store.putBoolean("dark", dark);
            drawApp();
        });
        header.addView(theme);
        Button settings = button("⚙");
        settings.setOnClickListener(v -> showSettings());
        header.addView(settings);
        wakeButton = button(store.getBoolean("wakeOptIn", false) ? "HEY TWINKLE · ON" : "HEY TWINKLE");
        wakeButton.setOnClickListener(v -> toggleWakeListening());
        header.addView(wakeButton);
        root.addView(header);

        OrbView orb = new OrbView(this);
        root.addView(orb, new LinearLayout.LayoutParams(-1, dp(170)));
        TextView subheading = label("YOUR PERSONAL AI COMPANION", 11, true);
        subheading.setTextColor(accent);
        subheading.setGravity(Gravity.CENTER);
        root.addView(subheading);

        status = label("Offline quick replies · connect a model in Settings", 12, false);
        status.setGravity(Gravity.CENTER);
        status.setTextColor(foreground);
        status.setPadding(0, dp(5), 0, dp(8));
        root.addView(status);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        transcript = new LinearLayout(this);
        transcript.setOrientation(LinearLayout.VERTICAL);
        transcript.setPadding(0, dp(4), 0, dp(8));
        scroll.addView(transcript);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (history.isEmpty()) {
            addBubble("Hi, I'm Twinkle. I can answer simple questions offline, research Wikipedia with citations, read text/CSV/DOCX/XLSX, and connect to a model you choose in Settings.", false);
        } else {
            for (ChatEntry entry : history) renderBubble(entry.text(), entry.user());
        }

        composer = new LinearLayout(this);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        messageInput = new EditText(this);
        messageInput.setSingleLine(false);
        messageInput.setMaxLines(3);
        messageInput.setHint("Ask in English, हिन्दी, or Hinglish…");
        messageInput.setHintTextColor(dark ? 0xFF8498AD : 0xFF718093);
        messageInput.setTextColor(foreground);
        messageInput.setBackgroundColor(panel);
        messageInput.setPadding(dp(12), dp(7), dp(12), dp(7));
        messageInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        messageInput.setOnEditorActionListener((view, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEND) {
                sendCurrentMessage();
                return true;
            }
            return false;
        });
        composer.addView(messageInput, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button mic = button("🎙");
        mic.setOnClickListener(v -> startVoiceInput());
        composer.addView(mic);
        Button attach = button("+");
        attach.setOnClickListener(v -> pickFile());
        composer.addView(attach);
        Button send = button("➤");
        send.setTextColor(accent);
        send.setOnClickListener(v -> sendCurrentMessage());
        composer.addView(send);
        root.addView(composer);
        root.addView(label("Optional “Hey Twinkle” listens only while the app is open. No background listening.", 10, false));
        if (wakeListening) status.setText("Listening for “Hey Twinkle” · foreground only · microphone active");
    }

    @Override
    protected void onStart() {
        super.onStart();
        activityVisible = true;
        if (store != null && store.getBoolean("wakeOptIn", false)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            mainHandler.postDelayed(wakeRestart, 350);
        }
    }

    @Override
    protected void onStop() {
        activityVisible = false;
        stopWakeListening();
        super.onStop();
    }

    private void sendCurrentMessage() {
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) return;
        Uri image = pendingImage;
        if (image != null && !store.get("endpoint", "").isBlank()) {
            new AlertDialog.Builder(this).setTitle("Send image to model?")
                    .setMessage("The selected image and your question will be sent to the model endpoint configured in Settings. Continue only if you trust that service.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Send", (dialog, which) -> dispatchMessage(text, image))
                    .show();
            return;
        }
        dispatchMessage(text, image);
    }

    private void dispatchMessage(String text, Uri image) {
        messageInput.setText("");
        pendingImage = null;
        addBubble(text + (image == null ? "" : "\n[image attached]"), true);
        status.setText("Thinking…");
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        if (normalized.startsWith("remember ")) {
            String answer = saveMemory(text.replaceFirst("(?i)^remember\\s+", ""));
            addBubble(answer, false);
            status.setText(store.getBoolean("memoryEnabled", false) ? "Encrypted memory updated" : "Memory is off");
        } else if (normalized.equals("forget everything") || normalized.equals("forget my memory")) {
            store.remove("memory");
            addBubble("Cleared saved personal memory from this device.", false);
            status.setText("Personal memory cleared");
        } else if (normalized.startsWith("research ")) {
            research(text.substring(9).trim());
        } else {
            askModel(text, image);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_MIC_PERMISSION) return;
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            wakeAfterPermission = false;
            speechAfterPermission = false;
            Toast.makeText(this, "Microphone permission was not granted.", Toast.LENGTH_SHORT).show();
        } else if (wakeAfterPermission) {
            wakeAfterPermission = false;
            store.putBoolean("wakeOptIn", true);
            drawApp();
            startWakeListening();
        } else if (speechAfterPermission) {
            speechAfterPermission = false;
            startVoiceInput();
        }
    }

    private void toggleWakeListening() {
        if (store.getBoolean("wakeOptIn", false)) {
            store.putBoolean("wakeOptIn", false);
            stopWakeListening();
            status.setText("Wake phrase off · background listening is not supported");
            drawApp();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            wakeAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC_PERMISSION);
            return;
        }
        store.putBoolean("wakeOptIn", true);
        drawApp();
        startWakeListening();
    }

    private void startWakeListening() {
        if (!activityVisible || !store.getBoolean("wakeOptIn", false) || wakeListening) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.setText("No speech recognizer installed · mic button remains available");
            store.putBoolean("wakeOptIn", false);
            return;
        }
        if (wakeRecognizer == null) {
            wakeRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            wakeRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    status.setText("Listening for “Hey Twinkle” · foreground only · microphone active");
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onRmsChanged(float rmsdB) {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onError(int error) {
                    wakeListening = false;
                    if (activityVisible && store.getBoolean("wakeOptIn", false) && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        mainHandler.postDelayed(wakeRestart, 900);
                    } else {
                        status.setText("Wake listening stopped · check microphone permission");
                    }
                }
                @Override public void onResults(Bundle results) {
                    wakeListening = false;
                    ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (matches != null) {
                        for (String match : matches) {
                            String normalized = match.toLowerCase(Locale.ROOT);
                            int phrase = normalized.indexOf("hey twinkle");
                            if (phrase >= 0) {
                                store.putBoolean("wakeOptIn", false);
                                stopWakeListening();
                                wakeButton.setText("HEY TWINKLE");
                                String command = match.substring(phrase + "hey twinkle".length()).trim();
                                if (command.isEmpty()) {
                                    status.setText("Wake phrase heard · say a command after “Hey Twinkle” next time");
                                } else {
                                    messageInput.setText(command);
                                    sendCurrentMessage();
                                }
                                return;
                            }
                        }
                    }
                    mainHandler.postDelayed(wakeRestart, 400);
                }
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}
            });
        }
        Intent listen = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        listen.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        listen.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        listen.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        listen.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say Hey Twinkle");
        try {
            wakeListening = true;
            wakeRecognizer.startListening(listen);
        } catch (RuntimeException exception) {
            wakeListening = false;
            status.setText("Wake listening could not start: " + exception.getMessage());
        }
    }

    private void stopWakeListening() {
        mainHandler.removeCallbacks(wakeRestart);
        if (wakeRecognizer != null && wakeListening) {
            wakeRecognizer.cancel();
            wakeListening = false;
        }
    }

    private void askModel(String question, Uri image) {
        String endpoint = store.get("endpoint", "").trim();
        String model = store.get("model", "qwen2.5:3b").trim();
        if (endpoint.isEmpty()) {
            String answer = localReply(question, image != null);
            addBubble(answer, false);
            status.setText("Offline quick replies · no model endpoint configured");
            speak(answer, detectLanguage(question));
            return;
        }
        worker.execute(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject payload = new JSONObject();
                payload.put("model", model);
                JSONArray messages = new JSONArray();
                String lang = detectLanguage(question);
                String system = "You are TWINKLE, a helpful personal assistant. Reply naturally in the user's language (" + lang
                        + "). Never claim to perform device actions. Ask permission before consequential actions. Do not invent citations. "
                        + (store.getBoolean("memoryEnabled", false) && store.getBoolean("shareMemory", false)
                        ? "User-approved local notes for this conversation: " + store.get("memory", "") : "");
                messages.put(new JSONObject().put("role", "system").put("content", system));
                if (image == null) {
                    messages.put(new JSONObject().put("role", "user").put("content", question));
                } else {
                    String encoded = imageAsDataUrl(image);
                    JSONArray parts = new JSONArray();
                    parts.put(new JSONObject().put("type", "text").put("text", question));
                    parts.put(new JSONObject().put("type", "image_url")
                            .put("image_url", new JSONObject().put("url", encoded)));
                    messages.put(new JSONObject().put("role", "user").put("content", parts));
                }
                payload.put("messages", messages);
                URL serviceUrl = new URL(endpoint);
                boolean secure = "https".equalsIgnoreCase(serviceUrl.getProtocol());
                if (!secure && !"http".equalsIgnoreCase(serviceUrl.getProtocol())) {
                    throw new IllegalArgumentException("Only HTTPS endpoints and trusted local HTTP endpoints are supported.");
                }
                String host = serviceUrl.getHost().toLowerCase(Locale.ROOT);
                if (!secure && (!isLocalHost(host) || !store.get("apiKey", "").isEmpty())) {
                    throw new SecurityException("HTTP is allowed only for a trusted local model without an API key. Use HTTPS for remote endpoints and keys.");
                }
                connection = (HttpURLConnection) serviceUrl.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(12_000);
                connection.setReadTimeout(45_000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                String key = store.get("apiKey", "");
                if (!key.isEmpty()) connection.setRequestProperty("Authorization", "Bearer " + key);
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(payload.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = connection.getResponseCode();
                InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String response = readText(stream, 512_000);
                if (code < 200 || code >= 300) throw new IllegalStateException("Model service returned HTTP " + code + ": " + response);
                JSONObject result = new JSONObject(response);
                String answer = result.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim();
                runOnUiThread(() -> {
                    addBubble(answer, false);
                    status.setText("Connected to configured model · " + lang);
                    speak(answer, lang);
                });
            } catch (Exception e) {
                String message = "Model request failed: " + e.getMessage() + ". Check the endpoint, model, network, and vision support in Settings.";
                runOnUiThread(() -> {
                    addBubble(message, false);
                    status.setText("Model connection error");
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void research(String query) {
        if (query.isBlank()) {
            addBubble("Try: research [topic]. TWINKLE uses Wikipedia's public search API and includes links to the source pages.", false);
            return;
        }
        worker.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String url = "https://en.wikipedia.org/w/api.php?action=query&list=search&srsearch="
                        + java.net.URLEncoder.encode(query, "UTF-8") + "&format=json&srlimit=4";
                connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(15_000);
                connection.setRequestProperty("User-Agent", "TWINKLE-AI/1.0 (personal assistant)");
                String data = readText(connection.getInputStream(), 250_000);
                JSONArray hits = new JSONObject(data).getJSONObject("query").getJSONArray("search");
                StringBuilder answer = new StringBuilder("Wikipedia research results for “").append(query).append("”:\n");
                for (int i = 0; i < hits.length(); i++) {
                    JSONObject hit = hits.getJSONObject(i);
                    String title = hit.getString("title");
                    answer.append("\n").append(i + 1).append(". ").append(title).append("\n")
                            .append(android.text.Html.fromHtml(hit.optString("snippet", ""), android.text.Html.FROM_HTML_MODE_COMPACT).toString())
                            .append("\nSource: https://en.wikipedia.org/?curid=").append(hit.getLong("pageid")).append("\n");
                }
                if (hits.length() == 0) answer.append("\nNo matching pages were found.");
                String result = answer.toString();
                runOnUiThread(() -> {
                    addBubble(result, false);
                    status.setText("Research · Wikipedia API · sources linked");
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    addBubble("Research failed: " + e.getMessage() + ". Check your internet connection and try again.", false);
                    status.setText("Research connection error");
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String localReply(String question, boolean hasImage) {
        String lower = question.toLowerCase(Locale.ROOT);
        String lang = detectLanguage(question);
        if (lower.contains("time") || lower.contains("date") || question.contains("समय") || question.contains("तारीख")) {
            return "Your device time is " + new SimpleDateFormat("EEE, d MMM yyyy, h:mm a", Locale.getDefault()).format(new Date()) + ".";
        }
        if (hasImage) return "Image received. Visual analysis needs a configured vision-capable model endpoint (Settings → endpoint, model, and optional key). The image stays on this device unless you send it to that endpoint.";
        if (lower.matches(".*\\b(hello|hi|hey)\\b.*") || question.contains("नमस्ते")) return lang.equals("Hindi") ? "नमस्ते! मैं Twinkle हूँ। आज मैं आपकी कैसे मदद करूँ?" : "Hello! I'm Twinkle. How can I help today?";
        if (lower.contains("who are you") || lower.contains("your name") || question.contains("तुम कौन")) return "I'm TWINKLE, your personal assistant. Offline mode has quick replies; connect a local Ollama-compatible model or a cloud OpenAI-compatible endpoint in Settings for generative conversations.";
        if (lower.startsWith("remember ") || lower.startsWith("please remember ")) return saveMemory(question.replaceFirst("(?i)^(please )?remember\\s+", ""));
        if (lower.contains("memory") || lower.contains("याद")) return store.getBoolean("memoryEnabled", false)
                ? "Personal memory is on and stored encrypted on this device. Use Settings to review or clear it."
                : "Personal memory is off. You can enable it explicitly in Settings; saved notes stay encrypted on this device.";
        return "I'm in offline quick-reply mode, so I can't generate a reliable answer to that yet. In Settings, connect a local Ollama-compatible endpoint (for example your own Ollama server) or a cloud OpenAI-compatible endpoint. You can also use “research " + queryHint(question) + "” for cited Wikipedia results.";
    }

    private String saveMemory(String note) {
        if (!store.getBoolean("memoryEnabled", false)) return "Memory is off. Enable it in Settings first; I'll only save notes after you opt in.";
        String previous = store.get("memory", "");
        String combined = (previous.isEmpty() ? "" : previous + "\n") + note;
        store.put("memory", combined.length() > 4000 ? combined.substring(combined.length() - 4000) : combined);
        return "Saved that note to your encrypted on-device memory. Say “forget everything” to clear it in Settings.";
    }

    private static String queryHint(String text) {
        String trimmed = text.trim();
        return trimmed.length() > 50 ? trimmed.substring(0, 50) : trimmed;
    }

    private static boolean isLocalHost(String host) {
        return host.equals("localhost") || host.equals("127.0.0.1") || host.equals("::1") || host.equals("10.0.2.2")
                || host.startsWith("10.") || host.startsWith("192.168.") || host.endsWith(".local")
                || host.matches("172\\.(1[6-9]|2\\d|3[01])\\..*");
    }

    private static String detectLanguage(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.UnicodeScript.of(text.charAt(i)) == Character.UnicodeScript.DEVANAGARI) return "Hindi";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String token : new String[]{"hai", "hain", "hoon", "kaise", "kya", "mera", "mujhe", "nahi"}) {
            if (lower.matches(".*\\b" + token + "\\b.*")) return "Hinglish";
        }
        return "English";
    }

    private void showSettings() {
        LinearLayout fields = new LinearLayout(this);
        fields.setPadding(dp(20), dp(8), dp(20), dp(4));
        fields.setOrientation(LinearLayout.VERTICAL);
        EditText endpoint = field("OpenAI-compatible /v1/chat/completions URL (empty = offline)", store.get("endpoint", ""));
        EditText model = field("Model name (e.g. qwen2.5:3b)", store.get("model", "qwen2.5:3b"));
        EditText key = field("Optional API key (encrypted on device)", store.get("apiKey", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        fields.addView(endpoint);
        fields.addView(model);
        fields.addView(key);
        Switch memory = new Switch(this);
        memory.setText("Enable encrypted personal memory (on this device only)");
        memory.setTextColor(foreground);
        memory.setChecked(store.getBoolean("memoryEnabled", false));
        fields.addView(memory);
        Switch shareMemory = new Switch(this);
        shareMemory.setText("Allow sharing saved notes with the configured model");
        shareMemory.setTextColor(foreground);
        shareMemory.setChecked(store.getBoolean("shareMemory", false));
        fields.addView(shareMemory);
        Button clear = button("Clear saved memory");
        fields.addView(clear);
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Clear saved memory?")
                .setMessage("This permanently removes Twinkle's encrypted notes from this device.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear", (dialog, which) -> {
                    store.remove("memory");
                    Toast.makeText(this, "On-device memory cleared.", Toast.LENGTH_SHORT).show();
                }).show());
        new AlertDialog.Builder(this).setTitle("TWINKLE settings")
                .setMessage("Free/open model option: run Ollama and enter its reachable OpenAI-compatible URL and model. Keep API keys private; use HTTPS for remote services. Android microphone listening is foreground-only.")
                .setView(fields).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    store.put("endpoint", endpoint.getText().toString().trim());
                    store.put("model", model.getText().toString().trim().isEmpty() ? "qwen2.5:3b" : model.getText().toString().trim());
                    if (key.getText().length() == 0) store.remove("apiKey");
                    else store.put("apiKey", key.getText().toString());
                    store.putBoolean("memoryEnabled", memory.isChecked());
                    store.putBoolean("shareMemory", memory.isChecked() && shareMemory.isChecked());
                    if (!memory.isChecked()) store.remove("memory");
                    status.setText(endpoint.getText().toString().trim().isEmpty() ? "Offline quick replies" : "Model endpoint configured");
                }).show();
    }

    private void pickFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "text/csv", "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "image/*"});
        startActivityForResult(intent, REQUEST_FILE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQUEST_VOICE) {
            if (data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS) != null
                    && !data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).isEmpty()) {
                messageInput.setText(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).get(0));
                sendCurrentMessage();
            }
        } else if (requestCode == REQUEST_FILE) {
            if (data.getData() == null) return;
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri, data.getFlags()
                        & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
            } catch (SecurityException ignored) {
                // Some document providers grant only temporary access.
            }
            String type = getContentResolver().getType(uri);
            if (type != null && type.startsWith("image/")) {
                pendingImage = uri;
                addBubble("Image attached. Ask a question to send it to your configured vision-capable model.", false);
                return;
            }
            try {
                String extracted = readDocument(uri);
                if (store.get("endpoint", "").isBlank()) {
                    addBubble(offlineFilePreview(extracted), false);
                    status.setText("File read locally · connect a model for analysis");
                } else {
                    new AlertDialog.Builder(this).setTitle("Send file text to model?")
                            .setMessage("Extracted text from this file will be sent to the endpoint configured in Settings. Continue only if you trust that service.")
                            .setNegativeButton("Cancel", (dialog, which) -> addBubble("File analysis canceled. No file content was sent.", false))
                            .setPositiveButton("Send for analysis", (dialog, which) ->
                                    sendPrompt("Please analyze this file. Explain its key points and mention uncertainty:\n\n" + extracted))
                            .show();
                }
            } catch (Exception e) {
                addBubble("I couldn't read this file: " + e.getMessage()
                        + ". Supported text formats are TXT, CSV, DOCX and XLSX. PDF text extraction is not bundled.", false);
            }
        }
    }

    private String readDocument(Uri uri) throws Exception {
        String name = getContentResolver().getType(uri);
        String path = uri.getLastPathSegment() == null ? "" : uri.getLastPathSegment().toLowerCase(Locale.ROOT);
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IllegalStateException("The selected document is not readable.");
            if (path.endsWith(".pdf") || "application/pdf".equals(name)) throw new IllegalArgumentException("PDF parsing is not available in this build.");
            if (path.endsWith(".docx") || (name != null && name.contains("wordprocessingml"))) return readOfficeXml(stream, "word/document.xml", false);
            if (path.endsWith(".xlsx") || (name != null && name.contains("spreadsheetml"))) return readOfficeXml(stream, "xl/sharedStrings.xml", true);
            return readText(stream, MAX_FILE_BYTES);
        }
    }

    private String readOfficeXml(InputStream input, String desiredEntry, boolean spreadsheet) throws Exception {
        if (spreadsheet) return readSpreadsheet(input);
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().equals(desiredEntry)) {
                    ByteArrayOutputStream data = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = zip.read(buffer)) != -1) {
                        if (data.size() + count > MAX_FILE_BYTES) throw new IllegalArgumentException("Document exceeds the 1.5 MB text limit.");
                        data.write(buffer, 0, count);
                    }
                    StringBuilder text = new StringBuilder();
                    SAXParserFactory factory = SAXParserFactory.newInstance();
                    factory.setNamespaceAware(true);
                    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                    factory.newSAXParser().parse(new java.io.ByteArrayInputStream(data.toByteArray()), new DefaultHandler() {
                        @Override public void characters(char[] ch, int start, int length) {
                            if (text.length() < MAX_FILE_BYTES) text.append(ch, start, Math.min(length, MAX_FILE_BYTES - text.length())).append(' ');
                        }
                        @Override public void endElement(String uri, String localName, String qName) {
                            if ("p".equals(localName) || "row".equals(localName)) text.append('\n');
                        }
                    });
                    return text.toString().trim();
                }
            }
        }
        throw new IllegalArgumentException("No readable document content was found.");
    }

    private String readSpreadsheet(InputStream input) throws Exception {
        Map<String, byte[]> xmlEntries = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(input)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (!name.equals("xl/sharedStrings.xml") && !name.matches("xl/worksheets/sheet\\d+\\.xml")) continue;
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = zip.read(buffer)) != -1) {
                    if (data.size() + count > MAX_FILE_BYTES) throw new IllegalArgumentException("Spreadsheet component exceeds the 1.5 MB text limit.");
                    data.write(buffer, 0, count);
                }
                xmlEntries.put(name, data.toByteArray());
            }
        }

        List<String> sharedStrings = new ArrayList<>();
        byte[] shared = xmlEntries.get("xl/sharedStrings.xml");
        if (shared != null) {
            XmlPullParser parser = newXmlParser(shared);
            StringBuilder item = null;
            int event;
            while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "si".equals(parser.getName())) {
                    item = new StringBuilder();
                } else if (event == XmlPullParser.START_TAG && item != null && "t".equals(parser.getName())) {
                    item.append(parser.nextText());
                } else if (event == XmlPullParser.END_TAG && "si".equals(parser.getName()) && item != null) {
                    sharedStrings.add(item.toString());
                    item = null;
                }
            }
        }

        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, byte[]> entry : xmlEntries.entrySet()) {
            if (!entry.getKey().startsWith("xl/worksheets/")) continue;
            XmlPullParser parser = newXmlParser(entry.getValue());
            String cellType = "";
            int event;
            while ((event = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "row".equals(parser.getName())) {
                    if (text.length() > 0) text.append('\n');
                } else if (event == XmlPullParser.START_TAG && "c".equals(parser.getName())) {
                    cellType = parser.getAttributeValue(null, "t");
                    if (cellType == null) cellType = "";
                } else if (event == XmlPullParser.START_TAG
                        && ("v".equals(parser.getName()) || ("inlineStr".equals(cellType) && "t".equals(parser.getName())))) {
                    String cell = parser.nextText();
                    if ("s".equals(cellType)) {
                        try {
                            int index = Integer.parseInt(cell);
                            if (index >= 0 && index < sharedStrings.size()) cell = sharedStrings.get(index);
                        } catch (NumberFormatException ignored) {
                            // Preserve malformed indices as visible cell values.
                        }
                    }
                    text.append(cell).append('\t');
                    if (text.length() > MAX_FILE_BYTES) throw new IllegalArgumentException("Extracted spreadsheet text exceeds the 1.5 MB limit.");
                }
            }
        }
        if (text.length() == 0) throw new IllegalArgumentException("No readable worksheet content was found.");
        return text.toString().trim();
    }

    private XmlPullParser newXmlParser(byte[] xml) throws Exception {
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
        parser.setInput(new java.io.ByteArrayInputStream(xml), "UTF-8");
        return parser;
    }

    private void startVoiceInput() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) {
            Toast.makeText(this, "No microphone is available on this device.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            speechAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC_PERMISSION);
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "No speech recognition service is installed. You can still type.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak in Hindi, English, or Hinglish");
        try { startActivityForResult(intent, REQUEST_VOICE); }
        catch (Exception e) { Toast.makeText(this, "Speech recognition could not start: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void speak(String text, String language) {
        if (speech == null) return;
        Locale locale = language.equals("Hindi") ? new Locale("hi", "IN") : Locale.US;
        setSpeechVoice(locale);
        speech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "twinkle-reply");
    }

    private void setSpeechVoice(Locale locale) {
        if (speech == null) return;
        int result = speech.setLanguage(locale);
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            locale = Locale.US;
            speech.setLanguage(locale);
        }
        if (speech.getVoices() == null) return;
        String language = locale.getLanguage();
        for (android.speech.tts.Voice voice : speech.getVoices()) {
            String name = voice.getName().toLowerCase(Locale.ROOT);
            if (voice.getLocale().getLanguage().equals(language) && name.contains("female")) {
                speech.setVoice(voice);
                return;
            }
        }
    }

    private String imageAsDataUrl(Uri uri) throws Exception {
        try (InputStream input = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IllegalArgumentException("Image could not be opened.");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 8_000_000) throw new IllegalArgumentException("Image exceeds the 8 MB upload limit.");
                output.write(buffer, 0, count);
            }
            String mime = getContentResolver().getType(uri);
            if (mime == null || !mime.startsWith("image/")) mime = "image/jpeg";
            return "data:" + mime + ";base64," + android.util.Base64.encodeToString(output.toByteArray(), android.util.Base64.NO_WRAP);
        }
    }

    private void sendPrompt(String text) {
        addBubble("File attached for analysis", true);
        status.setText("Reading selected file…");
        askModel(text, null);
    }

    private String offlineFilePreview(String content) {
        String cleaned = content.trim();
        int words = cleaned.isEmpty() ? 0 : cleaned.split("\\s+").length;
        String excerpt = cleaned.length() > 1200 ? cleaned.substring(0, 1200) + "…" : cleaned;
        return "File parsed locally (" + cleaned.length() + " characters, " + words + " words). Offline mode has no document summarizer; this is only a preview. Connect a model in Settings for analysis.\n\n" + excerpt;
    }

    private static String readText(InputStream stream, int limit) throws Exception {
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > limit) throw new IllegalArgumentException("Response or document exceeds the " + limit + " byte limit.");
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void addBubble(String text, boolean user) {
        history.add(new ChatEntry(text, user));
        renderBubble(text, user);
    }

    private void renderBubble(String text, boolean user) {
        TextView bubble = label(text, 14, false);
        bubble.setTextColor(foreground);
        bubble.setAutoLinkMask(Linkify.WEB_URLS);
        bubble.setLinkTextColor(accent);
        bubble.setMovementMethod(LinkMovementMethod.getInstance());
        bubble.setBackgroundColor(user ? (dark ? 0xFF163A59 : 0xFFDCEFFF) : panel);
        bubble.setPadding(dp(13), dp(10), dp(13), dp(10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(user ? -2 : -1, -2);
        params.setMargins(user ? dp(34) : 0, dp(5), user ? 0 : dp(34), dp(5));
        bubble.setLayoutParams(params);
        transcript.addView(bubble);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private record ChatEntry(String text, boolean user) {}

    private EditText field(String hint, String value) {
        EditText edit = new EditText(this);
        edit.setHint(hint);
        edit.setText(value);
        edit.setTextColor(foreground);
        edit.setHintTextColor(dark ? 0xFF8498AD : 0xFF718093);
        edit.setSingleLine(true);
        return edit;
    }

    private TextView label(String text, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(foreground);
        if (bold) view.setTypeface(null, android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(foreground);
        button.setMinWidth(dp(44));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        stopWakeListening();
        if (wakeRecognizer != null) wakeRecognizer.destroy();
        if (speech != null) {
            speech.stop();
            speech.shutdown();
        }
        super.onDestroy();
    }
}
