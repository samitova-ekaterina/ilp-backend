package io.github.samitovaekaterina.ilp.coreexample;

import io.github.samitovaekaterina.ilp.common.error.ErrorCode;
import io.github.samitovaekaterina.ilp.materials.pdf.PdfReader;
import jakarta.persistence.EntityManager;
import java.io.File;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Calendar;
import java.util.Date;
import java.util.Formatter;
import java.util.GregorianCalendar;
import java.util.Properties;
import java.util.Random;
import java.util.ResourceBundle;
import java.util.Scanner;
import java.util.ServiceLoader;
import java.util.SplittableRandom;
import java.util.TimeZone;
import java.util.Timer;
import java.util.TimerTask;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.context.ApplicationContext;

/** Leaves a core in every way that its rule forbids: the rule must name each of them. */
// The old classes of dates are here on purpose: they are ways out of a core too.
@SuppressWarnings("java:S2143")
public class ReachesOutOfTheCore {

    public Instant asksAClock(Clock clock) {
        return clock.instant();
    }

    public boolean looksForAFile(Path file) {
        return Files.exists(file);
    }

    public long asksTheLengthOfAFile(File file) {
        return file.length();
    }

    public boolean asksTheDatabase(EntityManager database) {
        return database.isOpen();
    }

    public int countsThePagesByTheLibrary(PDDocument document) {
        return document.getNumberOfPages();
    }

    public boolean takesTheReaderItself(PdfReader reader) {
        return reader != null;
    }

    public String takesACodeOfTheApplication() {
        return ErrorCode.CSRF.getCode();
    }

    public boolean asksSpring(ApplicationContext spring) {
        return spring.containsBean("clock");
    }

    public boolean startsThreads(ExecutorService threads) {
        return threads.isShutdown();
    }

    public long asksTheJavaMachine() {
        return ManagementFactory.getRuntimeMXBean().getUptime();
    }

    public long measuresTheTimeItself() {
        return System.nanoTime();
    }

    public int asksTheComputer() {
        return Runtime.getRuntime().availableProcessors();
    }

    public String asksItsThread() {
        return Thread.currentThread().getName();
    }

    public int countsTheThreadsOfAGroup(ThreadGroup group) {
        return group.activeCount();
    }

    public Thread preparesAThread(Thread.Builder builder) {
        return builder.unstarted(() -> {});
    }

    public Thread preparesAThreadOfTheSystem(Thread.Builder.OfPlatform builder) {
        return builder.unstarted(() -> {});
    }

    public Thread preparesAVirtualThread(Thread.Builder.OfVirtual builder) {
        return builder.unstarted(() -> {});
    }

    public boolean takesAValueOfTheThread(ScopedValue<String> value) {
        return value.isBound();
    }

    public void givesAValueToTheThread(ScopedValue.Carrier values) {
        values.run(() -> {});
    }

    public boolean remembersForAThread(ThreadLocal<String> memory) {
        return memory.get() == null;
    }

    public boolean watchesAProcess(Process process) {
        return process.isAlive();
    }

    public boolean preparesAProcess(ProcessBuilder builder) {
        return builder.command().isEmpty();
    }

    public long asksItsProcess() {
        return ProcessHandle.current().pid();
    }

    public boolean asksAboutAProcess(ProcessHandle.Info process) {
        return process.command().isPresent();
    }

    public boolean writesToALog(System.Logger log) {
        return log.isLoggable(System.Logger.Level.INFO);
    }

    public boolean looksForALog(System.LoggerFinder finder) {
        return finder != null;
    }

    public Throwable takesAFailureOfAFile(UncheckedIOException failure) {
        return failure.getCause();
    }

    public boolean readsSettings(Properties settings) {
        return settings.isEmpty();
    }

    public boolean asksTheClassPath() {
        return ClassLoader.getSystemClassLoader() == null;
    }

    public int throwsDice(Random chance) {
        return chance.nextInt();
    }

    public int throwsOtherDice(SplittableRandom chance) {
        return chance.nextInt();
    }

    public int takesARandomName(UUID name) {
        return name.version();
    }

    public void waitsByATimer(Timer timer) {
        timer.cancel();
    }

    public boolean waitsByATaskOfATimer(TimerTask task) {
        return task.cancel();
    }

    public boolean takesADate(Date date) {
        return date.after(date);
    }

    public boolean takesACalendar(Calendar calendar) {
        return calendar.isLenient();
    }

    public boolean takesAnHeirOfACalendar(GregorianCalendar calendar) {
        return calendar.isLenient();
    }

    public String takesATimeZone(TimeZone zone) {
        return zone.getID();
    }

    public boolean readsByAScanner(Scanner scanner) {
        return scanner.hasNext();
    }

    public void writesByAFormatter(Formatter formatter) {
        formatter.flush();
    }

    public void writesToTheConsole() {
        IO.println("a line");
    }

    public boolean readsABundle(ResourceBundle bundle) {
        return bundle.containsKey("key");
    }

    public boolean loadsServices(ServiceLoader<Runnable> services) {
        return services.findFirst().isPresent();
    }
}
