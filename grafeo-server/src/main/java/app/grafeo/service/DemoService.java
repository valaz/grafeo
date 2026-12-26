package app.grafeo.service;

import app.grafeo.exeption.AppException;
import app.grafeo.model.*;
import app.grafeo.repository.IndicatorRepository;
import app.grafeo.repository.RoleRepository;
import app.grafeo.repository.UserRepository;
import com.google.common.base.Preconditions;
import com.google.common.base.Stopwatch;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.RandomStringGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import app.grafeo.model.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
public class DemoService {

    private static final Logger LOGGER = LoggerFactory.getLogger(DemoService.class);

    private static final String START_STRING_DATE = "2015-01-01";
    private static final String DEMO_USER = "Demo User";
    private static final String DEMO_EMAIL_POSTFIX = "%s@grafeo.app";
    private static final Map<String, Double> DEMO_BASE_PRICES = Map.of(
            "BTC", 60_000.0,
            "ETH", 3_000.0,
            "XRP", 2.0);
    private static final double DEFAULT_DEMO_BASE_PRICE = 100.0;

    private LoadingCache<String, Map<LocalDate, Double>> cryptos = CacheBuilder.newBuilder()
            .expireAfterWrite(12, TimeUnit.HOURS)
            .build(
                    new CacheLoader<String, Map<LocalDate, Double>>() {
                        public Map<LocalDate, Double> load(@NonNull String stockName) {
                            return generateCryptoData(stockName);
                        }
                    });

    private final UserRepository userRepository;

    private final IndicatorRepository indicatorRepository;

    private final RoleRepository roleRepository;

    private final PasswordEncoder passwordEncoder;

    private RandomStringGenerator generator = new RandomStringGenerator.Builder()
            .withinRange('a', 'z').build();

    @Value("${demoSessionDurationSeconds:600}")
    private long demoSessionDurationSeconds;

    @Autowired
    public DemoService(UserRepository userRepository, IndicatorRepository indicatorRepository, RoleRepository roleRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.indicatorRepository = indicatorRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public User generateDemoUser() {
        Stopwatch stopwatch = Stopwatch.createStarted();

        String generatedUsername = generator.generate(10);
        String email = String.format(DEMO_EMAIL_POSTFIX, generatedUsername);
        String generatedPassword = generator.generate(20);

        User savedUser = createDemoUser(DEMO_USER, email, email, generatedPassword);

        List<Indicator> demoIndicators = getDemoIndicators(savedUser);
        for (Indicator demoIndicator : demoIndicators) {
            demoIndicator.setCreatedBy(savedUser.getId());
            demoIndicator.setUpdatedBy(savedUser.getId());
            indicatorRepository.save(demoIndicator);
        }

        stopwatch.stop();
        long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
        LOGGER.info("Added demo user with id={}, username: {}; elapsed time: {} ms", savedUser.getId(), savedUser.getUsername(), elapsed);
        return savedUser;
    }


    @Scheduled(fixedRate = 5000)
    public void removeExpiredDemoUsers() {
        List<User> demoUsers = userRepository.findAllByIsDemo(true);
        for (User demoUser : demoUsers) {
            Instant createdAt = demoUser.getCreatedAt();
            Instant now = Instant.now();
            long duration = ChronoUnit.SECONDS.between(createdAt, now);
            if (duration >= demoSessionDurationSeconds) {
                List<Indicator> userDemoIndicators = indicatorRepository.findByCreatedBy(demoUser.getId());
                indicatorRepository.deleteAll(userDemoIndicators);
                userRepository.delete(demoUser);
                LOGGER.info("Removed expired demo user: id={}, username={}", demoUser.getId(), demoUser.getUsername());
            }
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public User createDemoUser(String name, String username, String email, String password) {
        User user = new User(name, username,
                email, password);

        user.setPassword(passwordEncoder.encode(user.getPassword()));
        user.setIsDemo(true);

        Role userRole = roleRepository.findByName(RoleName.ROLE_USER)
                .orElseThrow(() -> new AppException("User Role not set."));

        user.setRoles(Collections.singleton(userRole));

        return userRepository.save(user);
    }

    private List<Indicator> getDemoIndicators(User demoUser) {

        ExecutorService executorService = Executors.newFixedThreadPool(4);
        List<Indicator> demoIndicators = new ArrayList<>();
        executorService.execute(() -> demoIndicators.add(fillCryptoDemoIndicator(createDemoIndicator(demoUser, "Bitcoin price", "USD"), "BTC")));
        executorService.execute(() -> demoIndicators.add(fillCryptoDemoIndicator(createDemoIndicator(demoUser, "Bitcoin price", "USD"), "ETH")));
        executorService.execute(() -> demoIndicators.add(fillCryptoDemoIndicator(createDemoIndicator(demoUser, "Bitcoin price", "USD"), "XRP")));

        executorService.shutdown();
        try {
            executorService.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            LOGGER.error("Error while awaiting executor finish:", e);
            Thread.currentThread().interrupt();
        }
        return demoIndicators;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Indicator createDemoIndicator(User demoUser, String name, String unit) {
        Indicator indicator = new Indicator();
        indicator.setName(name);
        indicator.setUnit(unit);
        indicator.setCreatedBy(demoUser.getId());
        indicator.setUpdatedBy(demoUser.getId());
        return indicatorRepository.save(indicator);
    }

    private Indicator fillCryptoDemoIndicator(Indicator cryptoIndicator, String cryptoName) {
        try {
            cryptos.get(cryptoName).forEach((date, value) -> cryptoIndicator.addRecord(new app.grafeo.model.Record(value, date)));
        } catch (ExecutionException e) {
            LOGGER.error("Error while filling crypto demo indicator:", e);
        }

        return indicatorRepository.save(cryptoIndicator);
    }

    /**
     * Generates a plausible synthetic daily price series locally, so demo data
     * creation works fully offline without external market data providers.
     */
    private Map<LocalDate, Double> generateCryptoData(String cryptoName) {
        Preconditions.checkArgument(StringUtils.isNotBlank(cryptoName));
        Stopwatch stopwatch = Stopwatch.createStarted();

        double basePrice = DEMO_BASE_PRICES.getOrDefault(cryptoName.toUpperCase(Locale.ROOT), DEFAULT_DEMO_BASE_PRICE);
        Random random = new Random();
        Map<LocalDate, Double> values = new HashMap<>();

        LocalDate startDate = LocalDate.parse(START_STRING_DATE, DateTimeFormatter.ISO_LOCAL_DATE);
        LocalDate today = LocalDate.now();
        LocalDate date = startDate;
        double value = basePrice;
        while (!date.isAfter(today)) {
            // Mean-reverting random walk around the base price keeps values plausible and positive.
            double noise = random.nextGaussian() * 0.015;
            value = value + (basePrice - value) * 0.02 + value * noise;
            if (value <= 0) {
                value = basePrice;
            }
            values.put(date, Math.round(value * 100.0) / 100.0);
            date = date.plusDays(1);
        }

        stopwatch.stop();
        long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
        LOGGER.info("Generated demo price series for {}, points: {}; elapsed time: {} ms", cryptoName, values.size(), elapsed);
        return values;
    }

}
