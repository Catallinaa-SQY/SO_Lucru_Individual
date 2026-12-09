package planificator;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

/**
 * Punctul de intrare.
 *
 * <pre>
 * java -jar planificator.jar             interfata grafica
 * java -jar planificator.jar --consola   fara interfata: ruleaza sarcinile salvate si scrie jurnalul in consola
 * java -jar planificator.jar --test      ruleaza scenariile de test
 * </pre>
 *
 * Datele (jurnalul, iesirile proceselor, lista sarcinilor) stau in dosarul {@code date/},
 * sau in dosarul dat de variabila de mediu {@code PLANIFICATOR_DATE}.
 */
public final class Main {
    private Main() {
    }

    public static void main(String[] args) throws Exception {
        String mod = args.length > 0 ? args[0] : "--gui";
        switch (mod) {
            case "--test" -> System.exit(TestScenarii.ruleaza() ? 0 : 1);
            case "--consola" -> modConsola();
            case "--gui" -> modGrafic();
            default -> {
                System.err.println("Utilizare: java -jar planificator.jar [--gui | --consola | --test]");
                System.exit(2);
            }
        }
    }

    static Path dosarDate() {
        String d = System.getenv("PLANIFICATOR_DATE");
        return Path.of(d == null || d.isBlank() ? "date" : d);
    }

    private static void modGrafic() {
        Path date = dosarDate();
        Jurnal jurnal = new Jurnal(date.resolve("jurnal.log"), false);
        Planificator planificator = new Planificator(new ExecutorProces(date.resolve("iesiri")), jurnal);
        DepozitSarcini depozit = new DepozitSarcini(date.resolve("sarcini.properties"));

        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignorat) {
                // ramane aspectul implicit
            }
            FereastraPrincipala f = new FereastraPrincipala(planificator, depozit);
            f.setVisible(true);
            jurnal.info("Planificatorul a pornit (mod grafic), PID " + ProcessHandle.current().pid());
            f.adaugaToate(incarcaSalvate(depozit, jurnal));
        });
    }

    private static void modConsola() throws InterruptedException {
        Path date = dosarDate();
        Jurnal jurnal = new Jurnal(date.resolve("jurnal.log"), true);
        Planificator planificator = new Planificator(new ExecutorProces(date.resolve("iesiri")), jurnal);
        DepozitSarcini depozit = new DepozitSarcini(date.resolve("sarcini.properties"));

        // Ctrl+C sau "docker stop" trimit un semnal de oprire; carligul opreste curat procesele copil.
        Runtime.getRuntime().addShutdownHook(new Thread(planificator::close, "oprire"));

        jurnal.info("Planificatorul a pornit (mod consola), PID " + ProcessHandle.current().pid());
        List<Sarcina> sarcini = incarcaSalvate(depozit, jurnal);
        if (sarcini.isEmpty()) {
            // Fara sarcini salvate modul consola n-ar avea nimic de facut, asa ca pornim exemplele.
            jurnal.info("Nu exista sarcini salvate in " + depozit.getFisier() + ", incarc sarcinile de exemplu.");
            sarcini = Exemple.creeaza();
        }
        for (Sarcina s : sarcini) {
            try {
                planificator.adauga(s);
            } catch (RuntimeException e) {
                jurnal.info("Nu am putut adauga " + s + ": " + e.getMessage());
            }
        }
        jurnal.info("Apasa Ctrl+C pentru oprire.");
        Thread.currentThread().join(); // firul principal asteapta; munca o fac firele planificatorului
    }

    private static List<Sarcina> incarcaSalvate(DepozitSarcini depozit, Jurnal jurnal) {
        if (!depozit.exista()) return List.of();
        try {
            List<Sarcina> s = depozit.incarca();
            jurnal.info("Am incarcat " + s.size() + " sarcini din " + depozit.getFisier());
            return s;
        } catch (IOException | RuntimeException e) {
            jurnal.info("Nu pot citi " + depozit.getFisier() + ": " + e.getMessage());
            return List.of();
        }
    }
}
