package app.grafeo.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import app.grafeo.Application;
import app.grafeo.model.Indicator;
import app.grafeo.model.Record;
import app.grafeo.model.User;
import app.grafeo.repository.IndicatorRepository;
import app.grafeo.repository.RecordRepository;
import app.grafeo.repository.UserRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;


@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = Application.class)
@TestPropertySource(properties = {
        "environment=test",
})
public class DemoServiceTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IndicatorRepository indicatorRepository;

    @Autowired
    private RecordRepository recordRepository;

    @Autowired
    private DemoService demoService;

    @Test
    public void generateDemoUser() {
        User demoUser = demoService.generateDemoUser();

        Optional<User> user = userRepository.findByUsername(demoUser.getUsername());
        assertTrue(user.isPresent());
        assertEquals(demoUser.getEmail(), user.get().getEmail());
        assertEquals(demoUser.getName(), user.get().getName());
        assertFalse(userRepository.findAllByIsDemo(true).isEmpty());
        assertFalse(indicatorRepository.findByCreatedBy(demoUser.getId()).isEmpty());
        // FIXME: 07.05.2018 assertionError during maven test
//        assertTrue(!recordRepository.findByCreatedBy(demoUser.getId()).isEmpty());
    }

    @Test
    public void demoIndicatorsAreFilledWithLocallyGeneratedRecords() {
        User demoUser = demoService.generateDemoUser();

        List<Indicator> demoIndicators = indicatorRepository.findByCreatedBy(demoUser.getId());
        assertFalse(demoIndicators.isEmpty());
        assertEquals(4, demoIndicators.size());

        Map<String, String> expectedUnits = Map.of(
                "Bitcoin price", "USD",
                "Apple stock price", "USD",
                "Seattle temperature", "C",
                "Demo body weight", "kg");
        Map<String, double[]> expectedBounds = Map.of(
                "Bitcoin price", new double[]{100.0, 150_000.0},
                "Apple stock price", new double[]{5.0, 500.0},
                "Seattle temperature", new double[]{1.0, 35.0},
                "Demo body weight", new double[]{55.0, 95.0});

        Set<String> names = new HashSet<>();
        for (Indicator indicator : demoIndicators) {
            assertTrue(names.add(indicator.getName()), "Duplicate demo indicator name: " + indicator.getName());
        }
        assertEquals(expectedUnits.keySet(), names);

        LocalDate startDate = LocalDate.of(2015, 1, 1);
        LocalDate today = LocalDate.now();

        for (Indicator indicator : demoIndicators) {
            assertEquals(expectedUnits.get(indicator.getName()), indicator.getUnit(),
                    "Unexpected unit for indicator '" + indicator.getName() + "'");
            assertFalse(indicator.getUnit().isBlank());

            List<Record> records = indicator.getRecords();
            assertFalse(records.isEmpty(), "Indicator '" + indicator.getName() + "' has no records");

            double[] bounds = expectedBounds.get(indicator.getName());
            Set<LocalDate> dates = new HashSet<>();
            for (Record record : records) {
                assertNotNull(record.getValue());
                assertTrue(record.getValue() > 0, "Non-positive demo value: " + record.getValue());
                assertTrue(record.getValue() >= bounds[0] && record.getValue() <= bounds[1],
                        "Implausible value for '" + indicator.getName() + "': " + record.getValue());
                assertFalse(record.getDate().isBefore(startDate), "Date before demo start: " + record.getDate());
                assertFalse(record.getDate().isAfter(today), "Date in the future: " + record.getDate());
                assertTrue(dates.add(record.getDate()), "Duplicate demo record date: " + record.getDate());
            }

            List<LocalDate> sortedDates = new ArrayList<>(dates);
            Collections.sort(sortedDates);
            assertEquals(startDate, sortedDates.get(0),
                    "Unexpected first date for '" + indicator.getName() + "'");
            LocalDate previous = sortedDates.get(0);
            for (LocalDate date : sortedDates.subList(1, sortedDates.size())) {
                long gap = ChronoUnit.DAYS.between(previous, date);
                if ("Demo body weight".equals(indicator.getName())) {
                    assertEquals(7, gap, "Body weight must have weekly cadence");
                } else if ("Apple stock price".equals(indicator.getName())) {
                    assertTrue(gap == 1 || gap == 3, "Unexpected stock trading-day gap: " + gap);
                    assertTrue(date.getDayOfWeek().getValue() <= 5, "Stock price on weekend: " + date);
                } else {
                    assertEquals(1, gap, "Daily cadence gap expected for '" + indicator.getName() + "'");
                }
                previous = date;
            }
        }
    }

    @Test
    public void expiredDemoUser() throws InterruptedException {
        User demoUser = demoService.generateDemoUser();

        TimeUnit.SECONDS.sleep(6);
        assertFalse(userRepository.existsByUsernameIgnoreCase(demoUser.getUsername()));
        assertTrue(userRepository.findAllByIsDemo(true).isEmpty());
        assertTrue(indicatorRepository.findByCreatedBy(demoUser.getId()).isEmpty());
        assertTrue(recordRepository.findByCreatedBy(demoUser.getId()).isEmpty());
    }
}
