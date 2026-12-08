package planificator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Jurnalul evenimentelor: fiecare pornire, terminare, oprire sau eroare devine un rand in fisier.
 *
 * <p>Mai multe fire (planificatorul si lucratorii care asteapta procesele) scriu in acelasi timp.
 * Metodele de scriere sunt {@code synchronized}: scrierea unui rand este o sectiune critica, iar
 * fara excludere mutuala randurile a doua fire s-ar putea amesteca in fisier.</p>
 */
public final class Jurnal {
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Path fisier;
    private final boolean ecouInConsola;
    private final List<Consumer<String>> ascultatori = new CopyOnWriteArrayList<>();

    public Jurnal(Path fisier, boolean ecouInConsola) {
        this.fisier = fisier;
        this.ecouInConsola = ecouInConsola;
        try {
            Path dosar = fisier.toAbsolutePath().getParent();
            if (dosar != null) Files.createDirectories(dosar);
        } catch (IOException e) {
            throw new UncheckedIOException("Nu pot crea dosarul jurnalului " + fisier, e);
        }
    }

    public Path getFisier() {
        return fisier;
    }

    /** Ascultatorul primeste fiecare rand nou (folosit de fereastra Swing pentru panoul de jurnal). */
    public void adaugaAscultator(Consumer<String> ascultator) {
        ascultatori.add(ascultator);
    }

    /** Scrie un eveniment legat de o sarcina, de exemplu PORNIT, TERMINAT sau TIMEOUT. */
    public synchronized void eveniment(Sarcina sarcina, String eveniment, String detalii) {
        String text = String.format("%-4s %-24s | %-10s | %s", "#" + sarcina.getId(),
                scurteaza(sarcina.getNume(), 24), eveniment, detalii == null ? "" : detalii);
        scrie(text);
    }

    /** Scrie un mesaj general, care nu tine de o singura sarcina. */
    public synchronized void info(String mesaj) {
        scrie(mesaj);
    }

    private void scrie(String text) {
        String rand = "[" + FORMAT.format(LocalDateTime.now()) + "] " + text;
        try {
            Files.writeString(fisier, rand + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("Nu pot scrie in jurnal: " + e.getMessage());
        }
        if (ecouInConsola) System.out.println(rand);
        for (Consumer<String> a : ascultatori) a.accept(rand);
    }

    private static String scurteaza(String text, int lungime) {
        return text.length() <= lungime ? text : text.substring(0, lungime - 1) + "...";
    }
}
