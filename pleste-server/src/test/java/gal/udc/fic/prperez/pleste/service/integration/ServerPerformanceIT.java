package gal.udc.fic.prperez.pleste.service.integration;

import etm.core.monitor.EtmMonitor;
import etm.core.monitor.EtmPoint;
import etm.core.monitor.FlatMonitor;
import etm.core.renderer.SimpleTextRenderer;
import etm.core.timer.Java15NanoTimer;
import gal.udc.fic.prperez.pleste.service.Application;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
		classes = Application.class,
		webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.datasource.url=jdbc:h2:mem:pleste-server-performance-test;DB_CLOSE_DELAY=-1")
@DisplayName("JETM execution-time measurements over real server endpoints")
public class ServerPerformanceIT {

	private static final int WARMUP_COUNT = 5;
	private static final int SAMPLE_COUNT = 100;
	private static final int LOAD_REQUEST_COUNT = 200;
	private static final int LOAD_CONCURRENCY = 10;
	private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(2);
	private static final String SEARCH_TEMPLATES_PATH = "/search/templates?query=template.name%7E%22.*%22";
	private static final Map<String, Long> P95_LIMITS_NANOS = Map.of(
			"/components", TimeUnit.MILLISECONDS.toNanos(350),
			SEARCH_TEMPLATES_PATH, TimeUnit.MILLISECONDS.toNanos(750),
			"/templates", TimeUnit.MILLISECONDS.toNanos(200),
			"/users", TimeUnit.MILLISECONDS.toNanos(180));
	private static final EtmMonitor MONITOR = new FlatMonitor(new Java15NanoTimer());
	private static final Map<String, EndpointMeasurements> MEASUREMENTS = new ConcurrentHashMap<>();

	@LocalServerPort
	private int port;

	private ApiTestClient api;
	private String adminToken;

	@BeforeAll
	static void startMonitor() {
		MONITOR.start();
	}

	@BeforeEach
	void initializeApiClient() {
		api = new ApiTestClient(port);
		adminToken = api.login("root", "root");
		if (adminToken == null) {
			throw new IllegalStateException("Root login failed; cannot measure protected endpoints");
		}
	}

	@Test
	@DisplayName("GET /templates responds successfully and meets its p95 threshold")
	void getTemplatesRespondsSuccessfully() {
		assertEndpointMeetsP95("/templates");
	}

	@Test
	@DisplayName("GET /components responds successfully and meets its p95 threshold")
	void getComponentsRespondsSuccessfully() {
		assertEndpointMeetsP95("/components");
	}

	@Test
	@DisplayName("GET /users responds successfully and meets its p95 threshold")
	void getUsersRespondsSuccessfully() {
		assertEndpointMeetsP95("/users");
	}

	@Test
	@DisplayName("GET /search/templates responds successfully and meets its p95 threshold")
	void searchTemplatesRespondsSuccessfully() {
		assertEndpointMeetsP95(SEARCH_TEMPLATES_PATH);
	}

	@Test
	@DisplayName("Search endpoint error rate stays below one percent under controlled load")
	void searchEndpointErrorRateUnderConcurrentLoad() throws InterruptedException, ExecutionException {
		for (int sample = 0; sample < WARMUP_COUNT; sample++) {
			assertEquals(200, api.statusWithTimeout("GET", SEARCH_TEMPLATES_PATH, adminToken, REQUEST_TIMEOUT),
					"Warm-up request to search endpoint did not return HTTP 200");
		}

		ExecutorService executor = Executors.newFixedThreadPool(LOAD_CONCURRENCY);
		try {
			List<Callable<RequestMeasurement>> requests = new ArrayList<>(LOAD_REQUEST_COUNT);
			for (int request = 0; request < LOAD_REQUEST_COUNT; request++) {
				requests.add(() -> measureRequest(SEARCH_TEMPLATES_PATH));
			}

			long loadStart = System.nanoTime();
			List<Future<RequestMeasurement>> futures = executor.invokeAll(requests);
			long elapsedNanos = System.nanoTime() - loadStart;
			List<Long> durations = new ArrayList<>(LOAD_REQUEST_COUNT);
			int failedRequests = 0;
			int timedOutRequests = 0;
			for (Future<RequestMeasurement> future : futures) {
				RequestMeasurement measurement = future.get();
				durations.add(measurement.durationNanos());
				if (measurement.status() != 200) {
					failedRequests++;
				}
				if (measurement.timedOut()) {
					timedOutRequests++;
				}
			}

			EndpointMeasurements measurements = summarize(
					durations, failedRequests, timedOutRequests, elapsedNanos);
			MEASUREMENTS.put(SEARCH_TEMPLATES_PATH + " (concurrent load)", measurements);
			assertEquals(0, measurements.timeouts(), "Unexpected request timeout under concurrent load");
			double errorRate = (double) measurements.failedRequests() / measurements.totalRequests();
			assertTrue(errorRate < 0.01,
					() -> String.format(Locale.ROOT,
							"Search error rate under load was %.2f%% (%d/%d)",
							errorRate * 100,
							measurements.failedRequests(),
							measurements.totalRequests()));
		} finally {
			executor.shutdownNow();
		}
	}

	private void assertEndpointMeetsP95(String path) {
		for (int sample = 0; sample < WARMUP_COUNT; sample++) {
			assertEquals(200, api.statusWithTimeout("GET", path, adminToken, REQUEST_TIMEOUT),
					"Warm-up request to " + path + " did not return HTTP 200");
		}

		List<Long> durations = new ArrayList<>(SAMPLE_COUNT);
		int failedRequests = 0;
		int timedOutRequests = 0;
		for (int sample = 0; sample < SAMPLE_COUNT; sample++) {
			EtmPoint point = MONITOR.createPoint("GET " + path);
			RequestMeasurement request;
			try {
				request = measureRequest(path);
			} finally {
				point.collect();
			}
			durations.add(request.durationNanos());
			if (request.status() != 200) {
				failedRequests++;
			}
			if (request.timedOut()) {
				timedOutRequests++;
			}
		}

		EndpointMeasurements measurements = summarize(durations, failedRequests, timedOutRequests, 0);
		MEASUREMENTS.put(path, measurements);
		assertEquals(0, measurements.timeouts(), "Unexpected request timeout to " + path);
		assertEquals(0, measurements.failedRequests(),
				"One or more measured requests to " + path + " did not return HTTP 200");

		Long p95LimitNanos = P95_LIMITS_NANOS.get(path);
		if (p95LimitNanos == null) {
			throw new IllegalArgumentException("No p95 threshold configured for " + path);
		}
		assertTrue(measurements.p95Nanos() <= p95LimitNanos,
				() -> String.format(Locale.ROOT,
						"p95 for %s was %.3f ms; limit is %.3f ms",
						path,
						measurements.p95Nanos() / 1_000_000.0,
						p95LimitNanos / 1_000_000.0));
	}

	private RequestMeasurement measureRequest(String path) {
		long start = System.nanoTime();
		try {
			int status = api.statusWithTimeout("GET", path, adminToken, REQUEST_TIMEOUT);
			return new RequestMeasurement(status, System.nanoTime() - start, false);
		} catch (UncheckedIOException exception) {
			if (exception.getCause() instanceof HttpTimeoutException) {
				return new RequestMeasurement(0, System.nanoTime() - start, true);
			}
			throw exception;
		}
	}

	private static EndpointMeasurements summarize(
			List<Long> durations, int failedRequests, int timedOutRequests, long elapsedNanos) {
		durations.sort(Long::compareTo);
		int p50Index = (int) Math.ceil(0.50 * durations.size()) - 1;
		int p95Index = (int) Math.ceil(0.95 * durations.size()) - 1;
		return new EndpointMeasurements(
				durations.get(p50Index),
				durations.get(p95Index),
				durations.get(durations.size() - 1),
				failedRequests,
				timedOutRequests,
				durations.size(),
				elapsedNanos);
	}

	private record RequestMeasurement(int status, long durationNanos, boolean timedOut) {
	}

	private record EndpointMeasurements(
			long p50Nanos,
			long p95Nanos,
			long maxNanos,
			int failedRequests,
			int timeouts,
			int totalRequests,
			long elapsedNanos) {
	}

	@AfterAll
	static void writeMeasurements() throws IOException {
		MONITOR.stop();
		MONITOR.aggregate();
		Path report = Path.of("target", "jetm-reports", "integration-measurements.txt");
		Files.createDirectories(report.getParent());
		try (Writer writer = Files.newBufferedWriter(report, StandardCharsets.UTF_8)) {
			MONITOR.render(new SimpleTextRenderer(writer));
			writer.write(System.lineSeparator());
			for (Map.Entry<String, EndpointMeasurements> entry : MEASUREMENTS.entrySet().stream()
					.sorted(Map.Entry.comparingByKey())
					.toList()) {
				EndpointMeasurements measurements = entry.getValue();
				String metrics = String.format(Locale.ROOT,
						"%s p50: %.3f ms, p95: %.3f ms, max: %.3f ms, failed: %d/%d, timeouts: %d",
						entry.getKey(),
						measurements.p50Nanos() / 1_000_000.0,
						measurements.p95Nanos() / 1_000_000.0,
						measurements.maxNanos() / 1_000_000.0,
						measurements.failedRequests(),
						measurements.totalRequests(),
						measurements.timeouts());
				if (measurements.elapsedNanos() > 0) {
					metrics += String.format(Locale.ROOT,
							", concurrency: %d, throughput: %.2f requests/s",
							LOAD_CONCURRENCY,
							measurements.totalRequests() * 1_000_000_000.0 / measurements.elapsedNanos());
				}
				writer.write(metrics + System.lineSeparator());
			}
		}
	}
}
