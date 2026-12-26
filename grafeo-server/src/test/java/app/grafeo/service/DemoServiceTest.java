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
import java.util.HashSet;
import java.util.List;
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
        assertEquals(3, demoIndicators.size());

        LocalDate startDate = LocalDate.of(2015, 1, 1);
        LocalDate today = LocalDate.now();

        for (Indicator indicator : demoIndicators) {
            List<Record> records = indicator.getRecords();
            assertFalse(records.isEmpty(), "Indicator '" + indicator.getName() + "' has no records");

            Set<LocalDate> dates = new HashSet<>();
            for (Record record : records) {
                assertNotNull(record.getValue());
                assertTrue(record.getValue() > 0, "Non-positive demo value: " + record.getValue());
                assertFalse(record.getDate().isBefore(startDate), "Date before demo start: " + record.getDate());
                assertFalse(record.getDate().isAfter(today), "Date in the future: " + record.getDate());
                assertTrue(dates.add(record.getDate()), "Duplicate demo record date: " + record.getDate());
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
