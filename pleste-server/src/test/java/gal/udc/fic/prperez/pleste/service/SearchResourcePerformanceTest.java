package gal.udc.fic.prperez.pleste.service;

import etm.core.monitor.EtmMonitor;
import etm.core.monitor.EtmPoint;
import etm.core.monitor.FlatMonitor;
import etm.core.renderer.SimpleTextRenderer;
import etm.core.timer.Java15NanoTimer;
import gal.udc.fic.prperez.pleste.service.dao.SQLDaoFactoryUtil;
import gal.udc.fic.prperez.pleste.service.dao.template.SQLTemplateDao;
import gal.udc.fic.prperez.pleste.service.dao.template.Template;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("JETM unit performance measurements for SearchResource")
class SearchResourcePerformanceTest {

	private static final int TEMPLATE_COUNT = 2_000;
	private static final int SAMPLE_COUNT = 100;
	private static final String QUERY = "template.name~\".*\"";
	private static final EtmMonitor MONITOR = new FlatMonitor(new Java15NanoTimer());
	private static final Map<String, Long> P95_MEASUREMENTS = new ConcurrentHashMap<>();

	@Mock
	private SQLTemplateDao templateDao;

	private SearchResource resource;

	@BeforeAll
	static void startMonitor() {
		MONITOR.start();
	}

	@BeforeEach
	void initializeResourceWithRepresentativeCatalog() {
		List<Template> templates = IntStream.range(0, TEMPLATE_COUNT)
				.mapToObj(index -> {
					Template template = new Template();
					template.setName("template-" + index);
					return template;
				})
				.toList();
		when(templateDao.findAll()).thenReturn(templates);
		SQLDaoFactoryUtil daoFactory = new SQLDaoFactoryUtil(templateDao, null, null, null, null, null);
		resource = new SearchResource(daoFactory);

		resource.searchTemplates(QUERY, 0, TEMPLATE_COUNT);
		resource.clearTemplateCache(null);
	}

	@Test
	@DisplayName("Cold-cache template search returns the representative catalog")
	void coldCacheTemplateSearchReturnsTemplates() {
		assertEquals(TEMPLATE_COUNT, measureTemplateSearch("cold cache", true).results().size());
	}

	@Test
	@DisplayName("Warm-cache template search returns the representative catalog")
	void warmCacheTemplateSearchReturnsTemplates() {
		assertEquals(TEMPLATE_COUNT, measureTemplateSearch("warm cache", false).results().size());
	}

	@Test
	@DisplayName("Warm-cache template search is no slower than cold-cache search")
	void warmCacheTemplateSearchMeasuresRelativeExecutionTime() {
		PerformanceSamples coldSamples = measureTemplateSearch("cold cache", true);
		PerformanceSamples warmSamples = measureTemplateSearch("warm cache", false);
		assertTrue(warmSamples.p95Nanos() <= coldSamples.p95Nanos(),
				"Warm-cache search p95 should not exceed cold-cache search p95");
	}

	private PerformanceSamples measureTemplateSearch(String cacheState, boolean clearCachePerSample) {
		if (!clearCachePerSample) {
			resource.searchTemplates(QUERY, 0, TEMPLATE_COUNT);
		}

		List<Long> durations = new ArrayList<>(SAMPLE_COUNT);
		List<Template> result = List.of();
		for (int sample = 0; sample < SAMPLE_COUNT; sample++) {
			if (clearCachePerSample) {
				resource.clearTemplateCache(QUERY);
			}
			EtmPoint point = MONITOR.createPoint("SearchResource.searchTemplates (" + cacheState + ")");
			long start = System.nanoTime();
			try {
				result = resource.searchTemplates(QUERY, 0, TEMPLATE_COUNT);
			} finally {
				durations.add(System.nanoTime() - start);
				point.collect();
			}
		}
		durations.sort(Long::compareTo);
		int p95Index = (int) Math.ceil(0.95 * durations.size()) - 1;
		long p95Nanos = durations.get(p95Index);
		P95_MEASUREMENTS.put(cacheState, p95Nanos);
		return new PerformanceSamples(result, p95Nanos);
	}

	private record PerformanceSamples(List<Template> results, long p95Nanos) {
	}

	@AfterAll
	static void writeMeasurements() throws IOException {
		MONITOR.stop();
		MONITOR.aggregate();
		Path report = Path.of("target", "jetm-reports", "unit-measurements.txt");
		Files.createDirectories(report.getParent());
		try (Writer writer = Files.newBufferedWriter(report, StandardCharsets.UTF_8)) {
			MONITOR.render(new SimpleTextRenderer(writer));
			Long coldCacheP95Nanos = P95_MEASUREMENTS.get("cold cache");
			Long warmCacheP95Nanos = P95_MEASUREMENTS.get("warm cache");
			if (coldCacheP95Nanos == null || warmCacheP95Nanos == null) {
				throw new IllegalStateException("Missing p95 measurement for a cache scenario");
			}
			writer.write(String.format(Locale.ROOT, "%np95 cold cache: %.3f ms%np95 warm cache: %.3f ms%n",
					coldCacheP95Nanos / 1_000_000.0, warmCacheP95Nanos / 1_000_000.0));
		}
	}
}
