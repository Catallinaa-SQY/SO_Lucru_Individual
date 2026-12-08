package planificator;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Salveaza lista de sarcini intr-un fisier text (format .properties) si o incarca la pornire.
 * Se salveaza doar definitiile, nu si starea: la incarcare fiecare sarcina este programata din nou.
 *
 * <pre>
 * ids=1,2,3
 * sarcina.1.nume=Salut
 * sarcina.1.comanda=echo Salut
 * sarcina.1.tip=INTERVAL
 * ...
 * </pre>
 */
public final class DepozitSarcini {
    private final Path fisier;

    public DepozitSarcini(Path fisier) {
        this.fisier = fisier;
    }

    public Path getFisier() {
        return fisier;
    }

    public boolean exista() {
        return Files.isRegularFile(fisier);
    }

    public void salveaza(List<Sarcina> sarcini) throws IOException {
        Properties p = new Properties();
        List<String> ids = new ArrayList<>();
        for (Sarcina s : sarcini) {
            String k = "sarcina." + s.getId() + ".";
            ids.add(String.valueOf(s.getId()));
            p.setProperty(k + "nume", s.getNume());
            p.setProperty(k + "comanda", s.getComanda());
            p.setProperty(k + "tip", s.getTip().name());
            p.setProperty(k + "limita", String.valueOf(s.getLimitaSecunde()));
            switch (s.getTip()) {
                case INTERVAL -> p.setProperty(k + "intarziere", String.valueOf(s.getIntarziereSecunde()));
                case MOMENT_FIX -> p.setProperty(k + "ora", s.getOraFixa().toString());
                case PERIODIC -> p.setProperty(k + "perioada", String.valueOf(s.getPerioadaSecunde()));
                case CONDITIONAT -> p.setProperty(k + "dependenta", String.valueOf(s.getDependentaId()));
            }
        }
        p.setProperty("ids", String.join(",", ids));
        Path dosar = fisier.toAbsolutePath().getParent();
        if (dosar != null) Files.createDirectories(dosar);
        try (Writer w = Files.newBufferedWriter(fisier, StandardCharsets.UTF_8)) {
            p.store(w, "Sarcinile planificatorului (SO - lucrare individuala)");
        }
    }

    /** Citeste sarcinile in ordinea in care au fost salvate (o dependenta apare inaintea sarcinii care o foloseste). */
    public List<Sarcina> incarca() throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(fisier, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        List<Sarcina> rezultat = new ArrayList<>();
        String ids = p.getProperty("ids", "").trim();
        if (ids.isEmpty()) return rezultat;
        for (String text : ids.split(",")) {
            int id = Integer.parseInt(text.trim());
            String k = "sarcina." + id + ".";
            TipDeclansare tip = TipDeclansare.valueOf(cere(p, k + "tip"));
            String dep = p.getProperty(k + "dependenta");
            String ora = p.getProperty(k + "ora");
            rezultat.add(Sarcina.refacere(id,
                    cere(p, k + "nume"),
                    cere(p, k + "comanda"),
                    tip,
                    Long.parseLong(p.getProperty(k + "intarziere", "0")),
                    ora == null ? null : LocalDateTime.parse(ora),
                    Long.parseLong(p.getProperty(k + "perioada", "0")),
                    dep == null ? null : Integer.valueOf(dep),
                    Long.parseLong(cere(p, k + "limita"))));
        }
        return rezultat;
    }

    private static String cere(Properties p, String cheie) throws IOException {
        String v = p.getProperty(cheie);
        if (v == null) throw new IOException("Lipseste cheia " + cheie + " din fisierul de sarcini.");
        return v;
    }
}
