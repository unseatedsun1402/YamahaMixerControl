package MidiControl.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.management.OperatingSystemMXBean;
import MidiControl.Controls.CanonicalRegistry;
import MidiControl.SysexUtils.MappingFiles;
import MidiControl.SysexUtils.SysexMapping;
import MidiControl.SysexUtils.SysexMappingLoader;
import MidiControl.SysexUtils.SysexParser;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@Tag("stress")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientRoutineStressTest {

  @LocalServerPort
  private int port;

  @Test
  @Timeout(value = 240, unit = TimeUnit.SECONDS)
  void reportsMultiClientRoutinePerformance() throws Exception {
    int users = integerEnvironment("CLIENT_LOAD_USERS", 12);
    int rounds = integerEnvironment("CLIENT_LOAD_ROUNDS", 5);
    boolean changeProfiles =
        Boolean.parseBoolean(System.getenv().getOrDefault("CLIENT_LOAD_PROFILE_CHANGES", "true"));

    assertTrue(users > 0);
    assertTrue(rounds > 0);

    OperatingSystemMXBean os =
        (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
    Runtime runtime = Runtime.getRuntime();
    HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    CopyOnWriteArrayList<Long> httpLatencies = new CopyOnWriteArrayList<>();
    CopyOnWriteArrayList<Long> websocketLatencies = new CopyOnWriteArrayList<>();
    CopyOnWriteArrayList<Long> routineLatencies = new CopyOnWriteArrayList<>();
    CopyOnWriteArrayList<Long> profileLatencies = new CopyOnWriteArrayList<>();

    ExecutorService pool = Executors.newFixedThreadPool(users);
    List<CompletableFuture<Void>> futures = new ArrayList<>();

    long startedNanos = System.nanoTime();
    for (int user = 0; user < users; user++) {
      int userNumber = user;
      futures.add(CompletableFuture.runAsync(
          () -> runClientRoutine(
              userNumber,
              rounds,
              changeProfiles,
              http,
              httpLatencies,
              websocketLatencies,
              routineLatencies),
          pool));
    }

    CompletableFuture<Void> all = CompletableFuture.allOf(
        futures.toArray(CompletableFuture[]::new));
    all.join();

    if (changeProfiles) {
      for (int round = 0; round < rounds; round++) {
        String consoleType =
            round % 2 == 0 ? "YAMAHA_M7CL" : "YAMAHA_01V96I";
        long profileStarted = System.nanoTime();
        List<SysexMapping> mappings =
            SysexMappingLoader.loadMappingsFromResource(
                MappingFiles.getFilePathByKey(consoleType));
        assertTrue(mappings != null && !mappings.isEmpty());
        CanonicalRegistry rebuilt =
            new CanonicalRegistry(mappings, new SysexParser(mappings));
        rebuilt.setDeskType(consoleType);
        profileLatencies.add(
            TimeUnit.NANOSECONDS.toMillis(
                System.nanoTime() - profileStarted));
      }
    }
    long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    pool.shutdown();
    assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

    runtime.gc();
    MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
    double cpuLoad = os.getProcessCpuLoad();
    int threads = ManagementFactory.getThreadMXBean().getThreadCount();

    System.out.printf(
        Locale.US,
        "client_load,users=%d,rounds=%d,profileChanges=%s,elapsedMs=%d,"
            + "httpRoutines=%d,httpP50Ms=%d,httpP95Ms=%d,httpMaxMs=%d,"
            + "wsRoutines=%d,wsP50Ms=%d,wsP95Ms=%d,wsMaxMs=%d,"
            + "routineP50Ms=%d,routineP95Ms=%d,routineMaxMs=%d%n",
        users,
        rounds,
        changeProfiles,
        elapsedMillis,
        httpLatencies.size(),
        percentile(httpLatencies, 50),
        percentile(httpLatencies, 95),
        max(httpLatencies),
        websocketLatencies.size(),
        percentile(websocketLatencies, 50),
        percentile(websocketLatencies, 95),
        max(websocketLatencies),
        percentile(routineLatencies, 50),
        percentile(routineLatencies, 95),
        max(routineLatencies));
    if (changeProfiles) {
      System.out.printf(
          Locale.US,
          "profile_load,changes=%d,p50Ms=%d,p95Ms=%d,maxMs=%d%n",
          profileLatencies.size(),
          percentile(profileLatencies, 50),
          percentile(profileLatencies, 95),
          max(profileLatencies));
    }

    System.out.printf(
        Locale.US,
        "server_load,elapsedMs=%d,cpuPercent=%.2f,heapUsedMiB=%d,"
            + "heapCommittedMiB=%d,threadCount=%d%n",
        elapsedMillis,
        cpuLoad >= 0 ? cpuLoad * 100.0 : -1.0,
        heap.getUsed() / (1024 * 1024),
        heap.getCommitted() / (1024 * 1024),
        threads);
  }

  private void runClientRoutine(
      int userNumber,
      int rounds,
      boolean changeProfiles,
      HttpClient http,
      CopyOnWriteArrayList<Long> httpLatencies,
      CopyOnWriteArrayList<Long> websocketLatencies,
      CopyOnWriteArrayList<Long> routineLatencies) {
    try (SocketMessages socket =
             new SocketMessages(URI.create(
                 "ws://localhost:" + port + "/MidiControl/endpoint"))) {
      for (int round = 0; round < rounds; round++) {
        long routineStarted = System.nanoTime();

        String[] pages = {
          "/MidiControl/main.html",
          "/MidiControl/channel-detail.html",
          "/MidiControl/meters.html"
        };
        for (String page : pages) {
          long requestStarted = System.nanoTime();
          HttpResponse<String> response = http.send(
              HttpRequest.newBuilder(
                      URI.create("http://localhost:" + port + page))
                  .timeout(Duration.ofSeconds(10))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofString());
          assertEquals(200, response.statusCode());
          httpLatencies.add(
              TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - requestStarted));
        }

        measureSocketRequest(
            socket,
            "{\"type\":\"get-ui-bank\",\"payload\":{\"bankId\":\"bank.inputs\"}}",
            "ui-bank",
            websocketLatencies);

        JsonObject inputBank = measureSocketRequest(
            socket,
            "{\"type\":\"get-ui-bank\",\"payload\":{\"bankId\":\"bank.slot\"}}",
            "ui-bank",
            websocketLatencies);
        JsonArray contexts = inputBank.getAsJsonArray("contexts");
        assertTrue(contexts.size() > 0);
        String contextId = contexts.get(0).getAsString();

        measureSocketRequest(
            socket,
            "{\"type\":\"get-ui-model\",\"requestId\":\"detail-" + userNumber + "-" + round
                + "\",\"payload\":{\"contextId\":\"" + contextId
                + "\",\"uiType\":\"channel-detail-view\"}}",
            "ui-model",
            websocketLatencies);

        measureSocketRequest(
            socket,
            "{\"type\":\"subscribe-context\",\"requestId\":\"subscribe-" + userNumber + "-" + round
                + "\",\"payload\":{\"contextId\":\"" + contextId + "\"}}",
            "ack",
            websocketLatencies);

        routineLatencies.add(
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - routineStarted));
      }
    } catch (Exception exception) {
      throw new RuntimeException("Client " + userNumber + " routine failed", exception);
    }
  }

  private JsonObject measureSocketRequest(
      SocketMessages socket,
      String request,
      String expectedType,
      CopyOnWriteArrayList<Long> latencies)
      throws Exception {
    long started = System.nanoTime();
    JsonObject payload = socket.requestAndAwait(request, expectedType);
    latencies.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    return payload;
  }

  private static int integerEnvironment(String name, int defaultValue) {
    String value = System.getenv(name);
    if (value == null || value.isBlank()) return defaultValue;
    return Integer.parseInt(value);
  }

  private static long percentile(List<Long> values, int percentile) {
    if (values.isEmpty()) return 0;
    List<Long> sorted = new ArrayList<>(values);
    sorted.sort((left, right) -> Long.compare(left, right));
    int index = (int) Math.ceil(percentile / 100.0 * sorted.size()) - 1;
    return sorted.get(Math.max(0, Math.min(sorted.size() - 1, index)));
  }

  private static long max(List<Long> values) {
    long result = 0;
    for (Long value : values) result = Math.max(result, value);
    return result;
  }

  private final class SocketMessages implements AutoCloseable {
    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final StringBuilder fragments = new StringBuilder();
    private final WebSocket socket;

    SocketMessages(URI uri) {
      URI connectionUri =
          URI.create(uri + "?connectionId="
              + java.util.UUID.randomUUID());
      socket = HttpClient.newHttpClient()
          .newWebSocketBuilder()
          .buildAsync(connectionUri, new WebSocket.Listener() {
            @Override
            public void onOpen(WebSocket webSocket) {
              webSocket.request(1);
            }

            @Override
            public synchronized CompletionStage<?> onText(
                WebSocket webSocket,
                CharSequence data,
                boolean last) {
              fragments.append(data);
              if (last) {
                messages.add(fragments.toString());
                fragments.setLength(0);
              }
              webSocket.request(1);
              return CompletableFuture.completedFuture(null);
            }

            @Override
            public void onError(WebSocket webSocket, Throwable error) {
              failure.set(error);
            }
          })
          .join();
    }

    JsonObject requestAndAwait(String request, String expectedType) throws Exception {
      socket.sendText(request, true).join();
      JsonObject requestEnvelope =
          JsonParser.parseString(request).getAsJsonObject();
      String requestId =
          requestEnvelope.has("requestId")
              ? requestEnvelope.get("requestId").getAsString()
              : null;

      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
      while (System.nanoTime() < deadline) {
        Throwable error = failure.get();
        if (error != null) throw new AssertionError("WebSocket failed", error);

        String message = messages.poll(100, TimeUnit.MILLISECONDS);
        if (message == null) continue;

        JsonObject parsed = JsonParser.parseString(message).getAsJsonObject();
        if (requestId != null
            && (!parsed.has("requestId")
                || !requestId.equals(parsed.get("requestId").getAsString()))) {
          continue;
        }
        if ("error".equals(parsed.get("type").getAsString())) {
          throw new AssertionError("Server returned error: " + parsed);
        }
        if (expectedType.equals(parsed.get("type").getAsString())) {
          if (parsed.has("payload")) {
            return parsed.getAsJsonObject("payload");
          }
          return parsed;
        }
      }
      throw new AssertionError("Timed out waiting for " + expectedType);
    }

    @Override
    public void close() {
      socket.sendClose(WebSocket.NORMAL_CLOSURE, "test complete").join();
    }
  }
}
