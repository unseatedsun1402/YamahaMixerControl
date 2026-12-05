package MidiControl.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import MidiControl.UserInterface.ChannelName.ChannelNameAssembler;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EmbeddedPatchEndpointsTest {

    @LocalServerPort
    private int port;

    private String firstContext(JsonObject bank) {
        JsonArray contexts = bank.getAsJsonArray("contexts");
        assertTrue(contexts.size() > 0, "Patch bank should contain at least one context");
        return contexts.get(0).getAsString();
    }

    private String uiModelRequest(String contextId) {
        return """
                {"type":"get-ui-model","requestId":"patch-model","payload":{"contextId":"%s","uiType":"basic-patch-view"}}
                """.formatted(contextId);
    }

    private void assertPatchBank(
            SocketMessages socket,
            String bankId,
            int expectedContexts,
            String expectedTable) throws Exception {
        JsonObject bank = socket.requestAndAwait(
                "{\"type\":\"get-ui-bank\",\"payload\":{\"bankId\":\"" + bankId + "\"}}",
                "ui-bank");
        JsonArray contexts = bank.getAsJsonArray("contexts");
        assertEquals(expectedContexts, contexts.size(), bankId + " context count");

        JsonObject model = socket.requestAndAwait(
                uiModelRequest(contexts.get(0).getAsString()),
                "ui-model");
        JsonArray controls = model.getAsJsonArray("controls");
        assertFalse(controls.isEmpty(), bankId + " should contain a patch selector");
        JsonObject control = controls.asList().stream()
                .map(element -> element.getAsJsonObject())
                .filter(candidate -> "PATCH_SELECTOR".equals(candidate.get("logicId").getAsString()))
                .findFirst()
                .orElse(controls.get(0).getAsJsonObject());
        assertEquals(expectedTable, control.get("parameterTable").getAsString(),
                bankId + " should use PRM TABLE #" + expectedTable);
        assertFalse(control.getAsJsonArray("options").isEmpty(),
                bankId + " should expose valid table options");
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static final class SocketMessages implements AutoCloseable {
        private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private final AtomicReference<Throwable> failure = new AtomicReference<>();
        private final StringBuilder fragments = new StringBuilder();
        private final WebSocket socket;

        SocketMessages(URI uri) {
            URI connectionUri =URI.create(uri + "?connectionId=" + java.util.UUID.randomUUID());
            socket = HttpClient.newHttpClient()
                    .newWebSocketBuilder()
                    .buildAsync(connectionUri, new WebSocket.Listener() {
                        @Override
                        public void onOpen(WebSocket webSocket) {
                            webSocket.request(1);
                        }

                        @Override
                        public synchronized java.util.concurrent.CompletionStage<?> onText(
                            WebSocket webSocket,
                            CharSequence data,
                            boolean last) {

                            fragments.append(data);
                            if (last) {
                                messages.add(fragments.toString());
                                fragments.setLength(0);
                            }
                            webSocket.request(1);
                            return null;
                        }

                        @Override
                        public void onError(WebSocket webSocket,
                                Throwable error) {
                            failure.set(error);
                        }
                    })
                    .join();
        }

        void send(String message) {
            socket.sendText(message, true).join();
        }

        JsonObject awaitMessage(String expectedType)
                throws Exception {

            long deadline =
                    System.nanoTime()
                            + TimeUnit.SECONDS.toNanos(10);

            while (System.nanoTime() < deadline) {

                Throwable error = failure.get();

                if (error != null) {
                    throw new AssertionError(
                            "WebSocket failed",
                            error);
                }

                String message =
                        messages.poll(
                                100,
                                TimeUnit.MILLISECONDS);

                if (message == null) {
                    continue;
                }

                JsonObject parsed =
                        JsonParser.parseString(message)
                                .getAsJsonObject();

                if (expectedType.equals(
                        parsed.get("type").getAsString())) {

                    return parsed.getAsJsonObject("payload");
                }
            }

            throw new AssertionError(
                    "Timed out waiting for WebSocket message type "
                            + expectedType);
        }

        JsonObject requestAndAwait(
                String request,
                String expectedType)
                throws Exception {

            socket.sendText(request, true).join();
            JsonObject requestEnvelope =
                    JsonParser.parseString(request).getAsJsonObject();
            String expectedRequestId =
                    requestEnvelope.has("requestId")
                            ? requestEnvelope.get("requestId").getAsString()
                            : null;

            long deadline =
                    System.nanoTime()
                            + TimeUnit.SECONDS.toNanos(10);

            while (System.nanoTime() < deadline) {

                Throwable error = failure.get();

                if (error != null) {
                    throw new AssertionError(
                            "WebSocket failed",
                            error);
                }

                String message =
                        messages.poll(
                                100,
                                TimeUnit.MILLISECONDS);

                if (message == null) {
                    continue;
                }

                JsonObject parsed =
                        JsonParser.parseString(message)
                                .getAsJsonObject();

                if (expectedRequestId != null
                        && (!parsed.has("requestId")
                                || !expectedRequestId.equals(
                                        parsed.get("requestId").getAsString()))) {
                    continue;
                }

                if (expectedType.equals(
                        parsed.get("type").getAsString())) {

                    return parsed.getAsJsonObject("payload");
                }
            }

            throw new AssertionError(
                    "Timed out waiting for WebSocket message type "
                            + expectedType);
        }

        @Override
        public void close() {
            socket.sendClose(
                    WebSocket.NORMAL_CLOSURE,
                    "test complete")
                    .join();
        }
    }

    @Test
    void patchBanksBuildUiModelsWithAuthoritativeParameterTables() throws Exception {
        HttpResponse<String> settings = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/MidiControl/settings.html")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, settings.statusCode());

        try (SocketMessages socket = new SocketMessages(
                URI.create("ws://localhost:" + port + "/MidiControl/endpoint"))) {
            JsonObject inputBank = socket.requestAndAwait("""
                    {"type":"get-ui-bank","payload":{"bankId":"bank.inputs"}}
                    """, "ui-bank");
            String inputContext = firstContext(inputBank);

            JsonObject inputModel = socket.requestAndAwait(uiModelRequest(inputContext), "ui-model");
            JsonArray inputControls = inputModel.getAsJsonArray("controls");
            assertFalse(inputControls.isEmpty(),
                    "Input patch view should contain a selector control");
            JsonObject inputPatch = inputControls.asList().stream()
                    .map(element -> element.getAsJsonObject())
                    .filter(control -> "INPUT_PATCH".equals(control.get("controlRole").getAsString()))
                    .findFirst()
                    .orElseThrow();
            assertEquals("19", inputPatch.get("parameterTable").getAsString());
            assertTrue(inputPatch.getAsJsonArray("options").asList().stream()
                    .map(element -> element.getAsJsonObject())
                    .anyMatch(option -> option.get("source").getAsInt() == 1
                            && "AD1".equals(option.get("name").getAsString())));

            assertPatchBank(socket, "bank.slot", 16, "22");
            assertPatchBank(socket, "bank.omni", 4, "23");
            assertPatchBank(socket, "bank.digital2tr", 2, "25");
        }
    }

//     @Test  //does not work on ci actions
//     @Timeout(value = 20, unit = TimeUnit.SECONDS) 
    void settingsPageLoadsCurrentSettingsAndSaveProtocolIsHandled() throws Exception {
        HttpResponse<String> page = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/MidiControl/settings.html")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, page.statusCode());

        HttpResponse<String> script = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/MidiControl/js/settings.js")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, script.statusCode());
        assertTrue(script.body().contains("ws.requestSettings();"));
        assertTrue(script.body().contains("payload?.inputDeviceId"));
        assertTrue(script.body().contains("safeprofile:"));
        assertTrue(script.body().contains("throughputProfile"));
        assertTrue(script.body().contains("auth-status"));
        assertTrue(script.body().contains("auth-result"));

        HttpResponse<String> clientScript = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/MidiControl/js/websocketClient.js")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, clientScript.statusCode());
        assertTrue(clientScript.body().contains("\"get-settings\""));

        try (SocketMessages socket = new SocketMessages(
                URI.create("ws://localhost:" + port + "/MidiControl/endpoint"))) {

            JsonObject current = socket.requestAndAwait("""
                    {"type":"get-settings","requestId":"settings-load","payload":{}}
                    """, "ack");

            assertTrue(current.has("inputDeviceId"));
            assertTrue(current.has("outputDeviceId"));
            assertTrue(current.has("consoleType"));
            assertTrue(current.has("throughputProfile"));

            JsonObject applied = socket.requestAndAwait("""
                    {
                      "type":"save-midi-settings",
                      "requestId":"settings-save",
                      "payload":{
                        "inputDeviceId":0,
                        "outputDeviceId":0,
                        "consoleType":"YAMAHA_01V96I",
                        "safeprofile":true,
                        "mainprofile":false,
                        "highprofile":false
                      }
                    }
                    """, "ack");

            assertTrue(applied.has("midi_status") || applied.has("status"));
        }
    }

    @Test
    void serverAddressEndpointUsesTheRunningServerPort() throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri("/MidiControl/get-server-ip")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, response.statusCode());
        JsonObject payload = JsonParser.parseString(response.body()).getAsJsonObject();
        assertEquals("loc-request", payload.get("type").getAsString());
        String address = payload.get("payload").getAsString();
        assertTrue(address.startsWith("http://"));
        if (port == 80) {
            assertTrue(address.endsWith("/"),
                    "Address should omit the default port");
        } else {
            assertTrue(address.contains(":" + port + "/"),
                    "Address should use the embedded server's actual port");
        }
    }

    @Test
    void mainAndMeterPagesLinkToSettingsAndEachOther() throws Exception {
        HttpClient httpClient = HttpClient.newHttpClient();
        HttpResponse<String> main = httpClient.send(
                HttpRequest.newBuilder(uri("/MidiControl/main.html")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> meters = httpClient.send(
                HttpRequest.newBuilder(uri("/MidiControl/meters.html")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> ribbon = httpClient.send(
                HttpRequest.newBuilder(uri("/MidiControl/js/view-ribbon.js")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertEquals(200, main.statusCode());
        assertTrue(main.body().contains("view-ribbon"));
        assertEquals(200, ribbon.statusCode());
        assertTrue(ribbon.body().contains("settingsLink.href = \"/MidiControl/settings.html\""));
        assertTrue(ribbon.body().contains("metersLink.href = \"/MidiControl/meters.html\""));
        assertEquals(200, meters.statusCode());
        assertTrue(meters.body().contains("href=\"/MidiControl/settings.html\""));
        assertTrue(meters.body().contains("href=\"/MidiControl/main.html\""));
    }

    @Test
    void channelNameRequestReturnsNameUpdates() throws Exception {

        try (SocketMessages socket = new SocketMessages(
                URI.create("ws://localhost:" + port + "/MidiControl/endpoint"))) {

                ChannelNameAssembler.cacheName(
            "input.0",
            "Drums");

            socket.send("""
                {
                "type":"request-channel-names",
                "requestId":"test-names",
                "payload":{}
                }
                """);

            JsonObject update =
                    socket.awaitMessage("name-update");

            assertTrue(update.has("context-id"));
            assertTrue(update.has("name"));
        }
    }

    @Test
    void channelNameRequestIncludesMixNames() throws Exception {
        try (SocketMessages socket = new SocketMessages(
                URI.create("ws://localhost:" + port + "/MidiControl/endpoint"))) {
            
                ChannelNameAssembler.cacheName(
            "name.mix.0",
            "Drums");

            socket.send("""
                {
                "type":"request-channel-names",
                "requestId":"test-names",
                "payload":{}
                }
                """);

            boolean foundMix = false;

            for (int i = 0; i < 20 && !foundMix; i++) {
                JsonObject payload =
                        socket.awaitMessage("name-update");
                String context =
                        payload.get("context-id").getAsString();
                if (context.startsWith("name.mix.")) {
                    foundMix = true;
                }
            }

            assertTrue(
                foundMix,
                "Expected at least one mix name"
            );
        }
    }
}
