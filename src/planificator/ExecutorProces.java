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
 * Pornește procesul unei sarcini, îl așteaptă și îl oprește dacă depășește limita de timp.
 * Continuă ideea din lucrarea de laborator nr. 5 (lansatorul și monitorul browserului).
 */
public final class ExecutorProces {
    public static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");
    private static final DateTimeFormatter FORMAT_FISIER = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    /** Cât așteptăm după o cerere de oprire înainte de a opri procesul forțat. */
    private static final long ASTEPTARE_OPRIRE_SECUNDE = 3;

    private final Path dosarIesiri;

    public ExecutorProces(Path dosarIesiri) {
        this.dosarIesiri = dosarIesiri;
    }

    /**
     * Comanda scrisă de utilizator este dată interpretorului de comenzi al sistemului
     * (cmd.exe pe Windows, sh pe Linux și macOS). Așa merg și comenzile interne precum
     * {@code echo} sau {@code dir}, redirecționările și înlănțuirile cu {@code &&}.
     */
    static List<String> comandaCompleta(String text) {
        return WINDOWS ? List.of("cmd.exe", "/c", text) : List.of("sh", "-c", text);
    }

    /**
     * Rulează sarcina și blochează firul apelant până când procesul se termină sau expiră limita.
     * De aceea metoda se apelează doar din firele lucrătoare ale planificatorului, niciodată din firul Swing.
     *
     * @param laPornire primește procesul imediat după pornire (planificatorul îl ține minte ca să-l poată opri)
     */
    public RezultatExecutie ruleaza(Sarcina sarcina, Consumer<Process> laPornire) throws InterruptedException {
        LocalDateTime pornire = LocalDateTime.now();
        Path iesire = dosarIesiri.resolve("sarcina-" + sarcina.getId() + "-" + FORMAT_FISIER.format(pornire) + ".txt");

        ProcessBuilder pb = new ProcessBuilder(comandaCompleta(sarcina.getComanda()))
                // stderr în același fișier cu stdout
                .redirectErrorStream(true)
                // Ieșirea merge direct într-un fișier. Dacă am citi-o printr-un pipe și nu l-am goli,
                // bufferul pipe-ului s-ar umple, iar procesul s-ar bloca la următoarea scriere.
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
            // Planificatorul se închide: nu lăsăm procese orfane în urmă.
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
     * Oprește procesul și toți descendenții lui. Procesul pornit este interpretorul (cmd.exe sau sh),
     * iar comanda propriu-zisă (de exemplu ping) este procesul copil al acestuia. Dacă am opri doar
     * interpretorul, copilul ar rămâne orfan și ar continua să ruleze.
     *
     * <p>Lista descendenților se citește înainte de oprire: după ce părintele dispare, legătura
     * părinte-copil se pierde și copiii nu mai pot fi găsiți prin {@code descendants()}.</p>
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
            // Un copil care a ignorat cererea de oprire este oprit forțat.
            descendenti.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
