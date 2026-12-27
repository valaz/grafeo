package app.grafeo.service;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class DemoSeriesGeneratorTest {

    private static final LocalDate START = LocalDate.of(2015, 1, 1);
    private static final LocalDate END = LocalDate.of(2016, 12, 31);
    private static final List<String> PROFILE_NAMES = List.of(
            "Bitcoin price",
            "Apple stock price",
            "Seattle temperature",
            "Demo body weight");

    @Test
    public void profilesAreDeterministicReproducibleAndUnique() {
        assertEquals(PROFILE_NAMES.size(), PROFILE_NAMES.stream().distinct().count());

        for (String name : PROFILE_NAMES) {
            Map<LocalDate, Double> first = DemoService.generateDemoSeries(name, START, END);
            Map<LocalDate, Double> second = DemoService.generateDemoSeries(name, START, END);
            assertEquals(first, second, "Demo series must be reproducible for " + name);
            assertFalse(first.isEmpty());

            Map<LocalDate, Double> longer = DemoService.generateDemoSeries(name, START, END.plusYears(1));
            for (Map.Entry<LocalDate, Double> entry : first.entrySet()) {
                assertEquals(entry.getValue(), longer.get(entry.getKey()),
                        "Earlier synthetic values must not depend on the requested end date for " + name);
            }
            assertTrue(first.values().stream().distinct().count() > 10,
                    "Demo series should vary over time for " + name);
        }

        assertThrows(IllegalArgumentException.class,
                () -> DemoService.generateDemoSeries("Unknown profile", START, END));
    }

    @Test
    public void profilesUseDistinctCadences() {
        Map<LocalDate, Double> bitcoin = DemoService.generateDemoSeries("Bitcoin price", START, END);
        Map<LocalDate, Double> apple = DemoService.generateDemoSeries("Apple stock price", START, END);
        Map<LocalDate, Double> temperature = DemoService.generateDemoSeries("Seattle temperature", START, END);
        Map<LocalDate, Double> weight = DemoService.generateDemoSeries("Demo body weight", START, END);

        long daysInclusive = ChronoUnit.DAYS.between(START, END) + 1;
        assertEquals(daysInclusive, bitcoin.size());
        assertEquals(daysInclusive, temperature.size());
        assertEquals(START, bitcoin.keySet().iterator().next());
        assertEquals(START, temperature.keySet().iterator().next());

        long expectedWeekdays = 0;
        LocalDate cursor = START;
        while (!cursor.isAfter(END)) {
            if (cursor.getDayOfWeek() != DayOfWeek.SATURDAY && cursor.getDayOfWeek() != DayOfWeek.SUNDAY) {
                expectedWeekdays++;
                assertTrue(apple.containsKey(cursor), "Missing weekday stock record: " + cursor);
            } else {
                assertFalse(apple.containsKey(cursor), "Unexpected weekend stock record: " + cursor);
            }
            cursor = cursor.plusDays(1);
        }
        assertEquals(expectedWeekdays, apple.size());

        long expectedWeeks = ChronoUnit.DAYS.between(START, END) / 7 + 1;
        assertEquals(expectedWeeks, weight.size());
        assertEquals(START, weight.keySet().iterator().next());
        LocalDate previous = START;
        for (LocalDate date : weight.keySet()) {
            assertEquals(0, ChronoUnit.DAYS.between(previous, date) % 7,
                    "Body weight records must be weekly: " + date);
            previous = date;
        }
    }

    @Test
    public void profilesHavePlausibleBoundsAndDifferentTemporalBehavior() {
        Map<LocalDate, Double> bitcoin = DemoService.generateDemoSeries("Bitcoin price", START, END);
        Map<LocalDate, Double> apple = DemoService.generateDemoSeries("Apple stock price", START, END);
        Map<LocalDate, Double> temperature = DemoService.generateDemoSeries("Seattle temperature", START, END);
        Map<LocalDate, Double> weight = DemoService.generateDemoSeries("Demo body weight", START, END);

        assertAllInRange(bitcoin, 100.0, 150_000.0);
        assertAllInRange(apple, 5.0, 500.0);
        assertAllInRange(temperature, 1.0, 35.0);
        assertAllInRange(weight, 55.0, 95.0);

        // Financial profiles trend upward and Bitcoin is more volatile than Apple stock.
        assertTrue(bitcoin.get(START) > 0 && bitcoin.get(END) > bitcoin.get(START) * 2.0,
                "Bitcoin start=" + bitcoin.get(START) + " end=" + bitcoin.get(END));
        assertTrue(lastValue(apple) > apple.get(START) * 1.2,
                "Apple start=" + apple.get(START) + " end=" + lastValue(apple));
        assertTrue(averageAbsoluteChange(bitcoin) > averageAbsoluteChange(apple),
                "Bitcoin should be more volatile than Apple stock: " + averageAbsoluteChange(bitcoin)
                        + " vs " + averageAbsoluteChange(apple));

        // Temperature has a strong annual seasonal cycle.
        double januaryAverage = temperature.entrySet().stream()
                .filter(e -> e.getKey().getMonthValue() == 1)
                .mapToDouble(Map.Entry::getValue).average().orElseThrow();
        double julyAverage = temperature.entrySet().stream()
                .filter(e -> e.getKey().getMonthValue() == 7)
                .mapToDouble(Map.Entry::getValue).average().orElseThrow();
        assertTrue(julyAverage - januaryAverage > 8.0,
                "Temperature should show summer/winter seasonality");

        // Body weight changes gradually on a weekly cadence.
        double minWeight = weight.values().stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        double maxWeight = weight.values().stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        assertTrue(maxWeight - minWeight > 0.5 && maxWeight - minWeight < 10.0);
        assertTrue(maxWeeklyWeightChange(weight) <= 1.5,
                "Body weight should vary gradually week to week");
    }

    private static double lastValue(Map<LocalDate, Double> series) {
        Double last = null;
        for (double value : series.values()) {
            last = value;
        }
        assertNotNull(last);
        return last;
    }

    private static void assertAllInRange(Map<LocalDate, Double> series, double min, double max) {
        for (Map.Entry<LocalDate, Double> entry : series.entrySet()) {
            double value = entry.getValue();
            assertTrue(value >= min && value <= max,
                    "Value " + value + " out of bounds [" + min + ", " + max + "] on " + entry.getKey());
        }
    }

    private static double averageAbsoluteChange(Map<LocalDate, Double> series) {
        Double previous = null;
        double total = 0.0;
        int count = 0;
        for (double value : series.values()) {
            if (previous != null) {
                total += Math.abs(value - previous);
                count++;
            }
            previous = value;
        }
        return total / count;
    }

    private static double maxWeeklyWeightChange(Map<LocalDate, Double> series) {
        Double previous = null;
        double maximum = 0.0;
        for (double value : series.values()) {
            if (previous != null) {
                maximum = Math.max(maximum, Math.abs(value - previous));
            }
            previous = value;
        }
        return maximum;
    }
}
