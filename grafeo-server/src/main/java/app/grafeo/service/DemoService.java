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

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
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

    static final int DEMO_HISTORY_YEARS = 1;
    private static final int GAP_MIN_CONSECUTIVE_DAYS = 2;
    private static final int GAP_MAX_CONSECUTIVE_DAYS = 3;
    private static final int GAP_START_CHANCE_PERCENT = 4;
    private static final String DEMO_USER = "Demo User";
    private static final String DEMO_EMAIL_POSTFIX = "%s@grafeo.app";

    private enum DemoSeriesKind {
        FINANCIAL,
        TEMPERATURE,
        BODY_WEIGHT
    }

    private enum DemoCadence {
        DAILY,
        WEEKDAYS,
        WEEKLY
    }

    static final class DemoProfile {
        private final String name;
        private final String unit;
        private final DemoSeriesKind kind;
        private final DemoCadence cadence;
        private final long seed;
        private final double startValue;
        private final double growthPerYear;
        private final double volatility;
        private final double minValue;
        private final double maxValue;
        private final int decimals;

        DemoProfile(String name, String unit, DemoSeriesKind kind, DemoCadence cadence,
                    long seed, double startValue, double growthPerYear, double volatility,
                    double minValue, double maxValue, int decimals) {
            this.name = name;
            this.unit = unit;
            this.kind = kind;
            this.cadence = cadence;
            this.seed = seed;
            this.startValue = startValue;
            this.growthPerYear = growthPerYear;
            this.volatility = volatility;
            this.minValue = minValue;
            this.maxValue = maxValue;
            this.decimals = decimals;
        }

        String name() { return name; }
        String unit() { return unit; }
        DemoSeriesKind kind() { return kind; }
        DemoCadence cadence() { return cadence; }
        long seed() { return seed; }
        double startValue() { return startValue; }
        double growthPerYear() { return growthPerYear; }
        double volatility() { return volatility; }
        double minValue() { return minValue; }
        double maxValue() { return maxValue; }
        int decimals() { return decimals; }
    }

    // Each profile has its own seeded synthetic generator, cadence and plausible value bounds.
    private static final List<DemoProfile> DEMO_PROFILES = List.of(
            new DemoProfile("Bitcoin price", "USD", DemoSeriesKind.FINANCIAL, DemoCadence.DAILY,
                    20150101L, 320.0, 0.50, 0.035, 100.0, 150_000.0, 2),
            new DemoProfile("Apple stock price", "USD", DemoSeriesKind.FINANCIAL, DemoCadence.WEEKDAYS,
                    20150102L, 25.0, 0.20, 0.018, 5.0, 500.0, 2),
            new DemoProfile("Seattle temperature", "C", DemoSeriesKind.TEMPERATURE, DemoCadence.DAILY,
                    20150103L, 0.0, 0.0, 0.0, 1.0, 35.0, 1),
            new DemoProfile("Demo body weight", "kg", DemoSeriesKind.BODY_WEIGHT, DemoCadence.WEEKLY,
                    20150104L, 72.0, 0.0, 0.0, 55.0, 95.0, 1));

    private LoadingCache<String, Map<LocalDate, Double>> demoSeries = CacheBuilder.newBuilder()
            .expireAfterWrite(12, TimeUnit.HOURS)
            .build(
                    new CacheLoader<String, Map<LocalDate, Double>>() {
                        public Map<LocalDate, Double> load(@NonNull String profileName) {
                            LocalDate today = LocalDate.now();
                            return generateDemoSeries(profileName, today.minusYears(DEMO_HISTORY_YEARS), today);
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

        ExecutorService executorService = Executors.newFixedThreadPool(DEMO_PROFILES.size());
        List<Indicator> demoIndicators = Collections.synchronizedList(new ArrayList<>());
        for (DemoProfile profile : DEMO_PROFILES) {
            executorService.execute(() -> demoIndicators.add(
                    fillDemoIndicator(createDemoIndicator(demoUser, profile.name(), profile.unit()), profile.name())));
        }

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

    private Indicator fillDemoIndicator(Indicator indicator, String profileName) {
        try {
            demoSeries.get(profileName).forEach((date, value) -> indicator.addRecord(new app.grafeo.model.Record(value, date)));
        } catch (ExecutionException e) {
            LOGGER.error("Error while filling demo indicator:", e);
        }

        return indicatorRepository.save(indicator);
    }

    /**
     * Generates deterministic, clearly synthetic demo series locally, so demo data
     * creation works fully offline and is reproducible for the same profile and date range.
     */
    static Map<LocalDate, Double> generateDemoSeries(String profileName, LocalDate startDate, LocalDate endDate) {
        Preconditions.checkArgument(profileName != null);
        Preconditions.checkArgument(startDate != null && endDate != null && !endDate.isBefore(startDate));
        DemoProfile profile = DEMO_PROFILES.stream()
                .filter(candidate -> candidate.name().equals(profileName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown demo profile: " + profileName));
        return generateDemoSeries(profile, startDate, endDate);
    }

    private static Map<LocalDate, Double> generateDemoSeries(DemoProfile profile, LocalDate startDate, LocalDate endDate) {
        Stopwatch stopwatch = Stopwatch.createStarted();
        Random random = new Random(profile.seed());
        Map<LocalDate, Double> values = new LinkedHashMap<>();

        switch (profile.kind()) {
            case FINANCIAL -> generateFinancialSeries(profile, startDate, endDate, random, values);
            case TEMPERATURE -> generateTemperatureSeries(profile, startDate, endDate, random, values);
            case BODY_WEIGHT -> generateBodyWeightSeries(profile, startDate, endDate, random, values);
        }

        stopwatch.stop();
        long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
        LOGGER.info("Generated synthetic demo series for {}, points: {}; elapsed time: {} ms",
                profile.name(), values.size(), elapsed);
        return values;
    }

    private static void generateFinancialSeries(DemoProfile profile, LocalDate startDate, LocalDate endDate,
                                                Random random, Map<LocalDate, Double> values) {
        double value = profile.startValue();
        LocalDate date = startDate;
        while (!date.isAfter(endDate)) {
            boolean tradingDay = profile.cadence() != DemoCadence.WEEKDAYS
                    || (date.getDayOfWeek() != DayOfWeek.SATURDAY
                    && date.getDayOfWeek() != DayOfWeek.SUNDAY);
            if (tradingDay) {
                double elapsedYears = ChronoUnit.DAYS.between(startDate, date) / 365.25;
                double trendTarget = profile.startValue() * Math.exp(profile.growthPerYear() * elapsedYears);
                // Trend plus daily volatility keeps financial series bounded and non-constant.
                value = value + (trendTarget - value) * 0.03
                        + value * profile.volatility() * random.nextGaussian();
                if (!isSparseGapDay(profile, date)) {
                    values.put(date, roundAndClamp(value, profile));
                }
            }
            date = date.plusDays(1);
        }
    }

    private static void generateTemperatureSeries(DemoProfile profile, LocalDate startDate, LocalDate endDate,
                                                  Random random, Map<LocalDate, Double> values) {
        double weatherNoise = 0.0;
        LocalDate date = startDate;
        while (!date.isAfter(endDate)) {
            double seasonal = 12.0 + 8.0 * Math.sin(2.0 * Math.PI * (date.getDayOfYear() - 110.0) / 365.25);
            // Autocorrelated daily noise avoids implausible day-to-day temperature swings.
            weatherNoise = weatherNoise * 0.65 + random.nextGaussian() * 1.8;
            if (!isSparseGapDay(profile, date)) {
                values.put(date, roundAndClamp(seasonal + weatherNoise, profile));
            }
            date = date.plusDays(1);
        }
    }

    private static void generateBodyWeightSeries(DemoProfile profile, LocalDate startDate, LocalDate endDate,
                                                 Random random, Map<LocalDate, Double> values) {
        double value = profile.startValue();
        int week = 0;
        LocalDate date = startDate;
        while (!date.isAfter(endDate)) {
            double gradualTarget = 74.0 + 1.2 * Math.sin(2.0 * Math.PI * week / 52.0);
            value = value + (gradualTarget - value) * 0.08 + random.nextGaussian() * 0.12;
            values.put(date, roundAndClamp(value, profile));
            date = date.plusWeeks(1);
            week++;
        }
    }

    private static boolean isSparseGapDay(DemoProfile profile, LocalDate date) {
        if (profile.cadence() != DemoCadence.DAILY) {
            return false;
        }
        long epochDay = date.toEpochDay();
        for (int offset = 0; offset < GAP_MAX_CONSECUTIVE_DAYS; offset++) {
            long candidateStart = epochDay - offset;
            if (startsGap(profile, candidateStart)
                    && offset < gapLength(profile, candidateStart)) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsGap(DemoProfile profile, long epochDay) {
        if (!isGapCandidate(profile, epochDay)) {
            return false;
        }
        // Keep gap starts at least four days apart so gaps never merge beyond the maximum length.
        for (int lookBack = 1; lookBack <= GAP_MAX_CONSECUTIVE_DAYS; lookBack++) {
            if (isGapCandidate(profile, epochDay - lookBack)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isGapCandidate(DemoProfile profile, long epochDay) {
        long hash = mix(profile.seed() ^ (epochDay * 0x9E3779B97F4A7C15L));
        return Math.floorMod(hash, 100L) < GAP_START_CHANCE_PERCENT;
    }

    private static int gapLength(DemoProfile profile, long epochDay) {
        long hash = mix(profile.seed() + epochDay * 0xC2B2AE3D27D4EB4FL);
        int span = GAP_MAX_CONSECUTIVE_DAYS - GAP_MIN_CONSECUTIVE_DAYS + 1;
        return GAP_MIN_CONSECUTIVE_DAYS + (int) Math.floorMod(hash, (long) span);
    }

    private static long mix(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static double roundAndClamp(double value, DemoProfile profile) {
        double clamped = Math.max(profile.minValue(), Math.min(profile.maxValue(), value));
        double factor = Math.pow(10.0, profile.decimals());
        double rounded = Math.round(clamped * factor) / factor;
        return Math.max(profile.minValue(), Math.min(profile.maxValue(), rounded));
    }

}
