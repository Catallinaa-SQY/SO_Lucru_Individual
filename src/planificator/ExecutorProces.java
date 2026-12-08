package planificator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Porneste procesul unei sarcini, il asteapta si il opreste daca depaseste limita de timp.
 * Continua ideea din lucrarea de laborator nr. 5 (lansatorul si monitorul browserului).
 */
public final class ExecutorProces {
    public static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");
    private static final DateTimeFormatter FORMAT_FISIER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    /** Cat asteptam dupa o cerere de oprire inainte de a opri procesul fortat. */
    private static final long ASTEPTARE_OPRIRE_SECUNDE = 3;

    private final Path dosarIesiri;

    public ExecutorProces(Path dosarIesiri) {
        this.dosarIesiri = dosarIesiri;
    }

    /**
     * Comanda scrisa de utilizator este data interpretorului de comenzi al sistemului
     * (cmd.exe pe Windows, sh pe Linux si macOS). Asa merg si comenzile interne precum
     * {@code echo} sau {@code dir}, redirectionarile si inlantuirile cu {@code &&}.
     */
    static List<String> comandaCompleta(String text) {
        return WINDOWS ? List.of("cmd.exe", "/c", text) : List.of("sh", "-c", text);
    }

    /**
     * Ruleaza sarcina si blocheaza firul apelant pana cand procesul se termina sau expira limita.
     * De aceea metoda se apeleaza doar din firele lucratoare ale planificatorului, niciodata din firul Swing.
     *
     * @param laPornire primeste procesul imediat dupa pornire (planificatorul il tine minte ca sa-l poata opri)
     */
    public RezultatExecutie ruleaza(Sarcina sarcina, Consumer<Process> laPornire) throws InterruptedException {
        LocalDateTime pornire = LocalDateTime.now();
        Path iesire = dosarIesiri.resolve("sarcina-" + sarcina.getId() + "-" + FORMAT_FISIER.format(pornire) + ".txt");

        ProcessBuilder pb = new ProcessBuilder(comandaCompleta(sarcina.getComanda()))
                // stderr in acelasi fisier cu stdout
                .redirectErrorStream(true)
                // Iesirea merge direct intr-un fisier. Daca am citi-o printr-un pipe si nu l-am goli,
                // bufferul pipe-ului s-ar umple, iar procesul s-ar bloca la urmatoarea scriere.
                .redirectOutput(iesire.toFile());

        long t0 = System.nanoTime();
        Process proces;
        try {
            Files.createDirectories(dosarIesiri);
            proces = pb.start();
        } catch (IOException e) {
            return RezultatExecutie.esecLaPornire(pornire, e.getMessage());
        }
        laPornire.accept(proces);

        boolean terminatLaTimp;
        try {
            terminatLaTimp = proces.waitFor(sarcina.getLimitaSecunde(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            // Planificatorul se inchide: nu lasam procese orfane in urma.
            opresteArbore(proces);
            throw e;
        }
        if (!terminatLaTimp) {
            opresteArbore(proces);
        }
        long durataMs = (System.nanoTime() - t0) / 1_000_000;
        Integer cod = terminatLaTimp ? proces.exitValue() : null;
        return new RezultatExecutie(proces.pid(), pornire, durataMs, cod, !terminatLaTimp, iesire, null);
    }

    /**
     * Opreste procesul si toti descendentii lui. Procesul pornit este interpretorul (cmd.exe sau sh),
     * iar comanda propriu-zisa (de exemplu ping) este procesul copil al acestuia. Daca am opri doar
     * interpretorul, copilul ar ramane orfan si ar continua sa ruleze.
     *
     * <p>Lista descendentilor se citeste inainte de oprire: dupa ce parintele dispare, legatura
     * parinte-copil se pierde si copiii nu mai pot fi gasiti prin {@code descendants()}.</p>
     */
    public static void opresteArbore(Process proces) {
        List<ProcessHandle> descendenti = proces.descendants().toList();
        descendenti.forEach(ProcessHandle::destroy);
        proces.destroy();
        try {
            if (!proces.waitFor(ASTEPTARE_OPRIRE_SECUNDE, TimeUnit.SECONDS)) {
                descendenti.forEach(ProcessHandle::destroyForcibly);
                proces.destroyForcibly();
                proces.waitFor(ASTEPTARE_OPRIRE_SECUNDE, TimeUnit.SECONDS);
            }
            // Un copil care a ignorat cererea de oprire este oprit fortat.
            descendenti.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
