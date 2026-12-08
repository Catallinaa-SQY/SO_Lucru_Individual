package planificator;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * Scenariile de test, rulate cu {@code java -jar planificator.jar --test}. Fiecare scenariu
 * porneste procese reale si verifica starea finala, codul de iesire si jurnalul.
 * Nu foloseste biblioteci externe, ca proiectul sa se compileze doar cu javac.
 */
public final class TestScenarii {
    private static final boolean W = ExecutorProces.WINDOWS;
    /** O comanda care dureaza aproximativ n secunde. */
    private static String asteapta(int n) {
        return W ? "ping -n " + (n + 1) + " 127.0.0.1 >nul" : "sleep " + n;
    }

    private int reusite;
    private int esuate;
    private Planificator planificator;
    private final List<String> randuriJurnal = new CopyOnWriteArrayList<>();

    private TestScenarii() {
    }

    public static boolean ruleaza() throws Exception {
        return new TestScenarii().toate();
    }

    private boolean toate() throws Exception {
        Path dosar = Files.createTempDirectory("planificator-test");
        Jurnal jurnal = new Jurnal(dosar.resolve("jurnal.log"), false);
        jurnal.adaugaAscultator(randuriJurnal::add);
        planificator = new Planificator(new ExecutorProces(dosar.resolve("iesiri")), jurnal);
        System.out.println("Sistem: " + System.getProperty("os.name") + ", Java " + System.getProperty("java.version"));
        System.out.println("Date de test in: " + dosar + "\n");

        try {
            scenariu("1. Sarcina normala: ruleaza, cod 0, iesirea ajunge in fisier", this::sarcinaNormala);
            scenariu("2. Timeout: procesul lung este oprit impreuna cu copilul lui", this::timeout);
            scenariu("3. Lant conditionat A -> B: B porneste dupa succesul lui A", this::lantReusit);
            scenariu("4. Lant conditionat cu esec: C are cod 3, D nu porneste", this::lantEsuat);
            scenariu("5. Periodic: cel putin 3 rulari, apoi oprire", this::periodic);
            scenariu("6. Suprapunere: rularea periodica e sarita cat timp cea veche ruleaza", this::suprapunere);
            scenariu("7. Oprire manuala a unui proces in executie", this::oprireManuala);
            scenariu("8. Comanda inexistenta: sarcina devine ESUATA", this::comandaInexistenta);
            scenariu("9. Salvare si incarcare din fisier", () -> salvareIncarcare(dosar));
            scenariu("10. Validarea datelor la crearea sarcinilor", this::validare);
        } finally {
            planificator.close();
        }
        System.out.printf("%nRezultat: %d reusite, %d esuate%n", reusite, esuate);
        System.out.println("Jurnalul complet: " + jurnal.getFisier());
        return esuate == 0;
    }

    // ================================================================ scenarii

    private void sarcinaNormala() throws Exception {
        Sarcina s = Sarcina.laInterval("normala", "echo test-planificator", 1, 10);
        planificator.adauga(s);
        verifica(s.getUrmatoareaRulare() != null, "are ora urmatoarei rulari");
        astepta(() -> s.getStare() == Stare.FINALIZATA, 10_000, "starea FINALIZATA");
        RezultatExecutie r = s.getUltimulRezultat();
        verifica(r.codIesire() == 0, "cod de iesire 0");
        verifica(r.pid() > 0, "PID " + r.pid());
        verifica(Files.readString(r.fisierIesire(), java.nio.charset.Charset.defaultCharset())
                .contains("test-planificator"), "textul in fisierul de iesire");
        verifica(jurnalContine(s.getId(), "TERMINAT"), "evenimentul TERMINAT in jurnal");
    }

    private void timeout() throws Exception {
        Sarcina s = Sarcina.laInterval("timeout", asteapta(30), 0, 2);
        long t0 = System.currentTimeMillis();
        planificator.adauga(s);
        astepta(() -> planificator.pidActiv(s.getId()) > 0, 5_000, "procesul a pornit");
        ProcessHandle proces = ProcessHandle.of(planificator.pidActiv(s.getId())).orElseThrow();
        astepta(() -> proces.descendants().findAny().isPresent(), 5_000, "procesul are un copil (ping/sleep)");
        List<ProcessHandle> copii = proces.descendants().toList();
        astepta(() -> s.getStare() == Stare.OPRITA_TIMEOUT, 10_000, "starea OPRITA_TIMEOUT");
        long durata = System.currentTimeMillis() - t0;
        verifica(durata < 9_000, "oprit dupa " + durata + " ms, nu dupa 30 s");
        verifica(s.getUltimulRezultat().codIesire() == null, "fara cod de iesire (oprit fortat)");
        verifica(!proces.isAlive(), "interpretorul pid=" + proces.pid() + " nu mai ruleaza");
        astepta(() -> copii.stream().noneMatch(ProcessHandle::isAlive), 5_000,
                "copiii " + copii.stream().map(ProcessHandle::pid).toList() + " nu mai ruleaza");
    }

    private void lantReusit() throws Exception {
        Sarcina a = Sarcina.laInterval("A", "exit 0", 1, 10);
        planificator.adauga(a);
        Sarcina b = Sarcina.conditionata("B", "echo B", a.getId(), 10);
        planificator.adauga(b);
        verifica(b.getUrmatoareaRulare() == null, "B nu are ora, asteapta evenimentul");
        astepta(() -> b.getStare() == Stare.FINALIZATA, 10_000, "B FINALIZATA");
        verifica(b.getUltimulRezultat().pornire().isAfter(a.getUltimulRezultat().pornire()), "B a pornit dupa A");
    }

    private void lantEsuat() throws Exception {
        Sarcina c = Sarcina.laInterval("C", "exit 3", 1, 10);
        planificator.adauga(c);
        Sarcina d = Sarcina.conditionata("D", "echo D", c.getId(), 10);
        planificator.adauga(d);
        astepta(() -> c.getStare() == Stare.ESUATA, 10_000, "C ESUATA");
        verifica(c.getUltimulRezultat().codIesire() == 3, "codul de iesire al lui C este 3");
        Thread.sleep(1500);
        verifica(d.getStare() == Stare.PROGRAMATA && d.getNumarRulari() == 0, "D nu a rulat");
        verifica(jurnalContine(d.getId(), "NEINDEPL"), "evenimentul NEINDEPL in jurnal");
    }

    private void periodic() throws Exception {
        Sarcina s = Sarcina.periodica("periodic", "echo tic", 1, 5);
        planificator.adauga(s);
        astepta(() -> s.getNumarRulari() >= 3, 10_000, "3 rulari");
        planificator.opreste(s.getId());
        astepta(() -> !s.ruleazaAcum(), 5_000, "ultima rulare s-a terminat");
        int dupaOprire = s.getNumarRulari();
        Thread.sleep(2500);
        verifica(s.getNumarRulari() == dupaOprire, "dupa oprire nu mai ruleaza (" + dupaOprire + " rulari)");
        verifica(s.getUrmatoareaRulare() == null, "nu mai are ora de rulare");
    }

    private void suprapunere() throws Exception {
        Sarcina s = Sarcina.periodica("lenta", asteapta(3), 1, 10);
        planificator.adauga(s);
        astepta(() -> jurnalContine(s.getId(), "SARITA"), 8_000, "evenimentul SARITA in jurnal");
        planificator.opreste(s.getId());
        astepta(() -> !s.ruleazaAcum(), 10_000, "procesul s-a oprit");
        verifica(s.getNumarRulari() <= 1, "o singura rulare a pornit, cele suprapuse au fost sarite");
    }

    private void oprireManuala() throws Exception {
        Sarcina s = Sarcina.laInterval("manuala", asteapta(30), 0, 60);
        planificator.adauga(s);
        astepta(() -> planificator.pidActiv(s.getId()) > 0, 5_000, "procesul a pornit");
        long t0 = System.currentTimeMillis();
        planificator.opreste(s.getId());
        astepta(() -> s.getStare() == Stare.ANULATA, 10_000, "starea ANULATA");
        verifica(System.currentTimeMillis() - t0 < 6_000, "oprit in mai putin de 6 s");
    }

    private void comandaInexistenta() throws Exception {
        Sarcina s = Sarcina.laInterval("inexistenta", "comanda_care_nu_exista_123", 0, 10);
        planificator.adauga(s);
        astepta(() -> s.getStare() == Stare.ESUATA, 10_000, "starea ESUATA");
        verifica(s.getUltimulRezultat().codIesire() != 0, "cod de iesire " + s.getUltimulRezultat().codIesire());
    }

    private void salvareIncarcare(Path dosar) throws Exception {
        LocalDateTime ora = LocalDateTime.now().plusHours(2).withNano(0);
        Sarcina a = Sarcina.laInterval("Nume cu caractere speciale = : # !", "dir C:\\nu-exista & echo a=b:c #d", 7, 11);
        Sarcina b = Sarcina.laMomentFix("ora", "echo ora", ora, 12);
        Sarcina c = Sarcina.periodica("per", "echo p", 13, 14);
        Sarcina d = Sarcina.conditionata("cond", "echo c", a.getId(), 15);
        DepozitSarcini depozit = new DepozitSarcini(dosar.resolve("sarcini.properties"));
        depozit.salveaza(List.of(a, b, c, d));
        List<Sarcina> citite = depozit.incarca();
        verifica(citite.size() == 4, "4 sarcini citite");
        Sarcina a2 = citite.get(0);
        verifica(a2.getId() == a.getId() && a2.getNume().equals(a.getNume()) && a2.getComanda().equals(a.getComanda())
                && a2.getIntarziereSecunde() == 7 && a2.getLimitaSecunde() == 11, "sarcina A identica (cu caractere speciale)");
        verifica(citite.get(1).getOraFixa().equals(ora), "ora fixa pastrata");
        verifica(citite.get(2).getPerioadaSecunde() == 13, "perioada pastrata");
        verifica(citite.get(3).getDependentaId() == a.getId(), "dependenta pastrata");
        Sarcina noua = Sarcina.laInterval("noua", "echo x", 1, 1);
        verifica(noua.getId() > d.getId(), "id-urile noi nu se suprapun cu cele incarcate");
    }

    private void validare() {
        respinge(() -> Sarcina.periodica("x", "echo", 0, 5), "perioada 0");
        respinge(() -> Sarcina.laInterval("x", "  ", 1, 5), "comanda goala");
        respinge(() -> Sarcina.laInterval("", "echo", 1, 5), "nume gol");
        respinge(() -> Sarcina.laInterval("x", "echo", 1, 0), "limita 0");
        respinge(() -> Sarcina.laMomentFix("x", "echo", null, 5), "fara ora");
        respinge(() -> planificator.adauga(Sarcina.conditionata("x", "echo", 99_999, 5)), "dependenta inexistenta");
        Sarcina a = Sarcina.laInterval("are copil", "echo", 3600, 5);
        planificator.adauga(a);
        planificator.adauga(Sarcina.conditionata("copil", "echo", a.getId(), 5));
        respinge(() -> planificator.sterge(a.getId()), "stergerea unei sarcini de care depinde alta");
    }

    // ================================================================ utilitare

    private interface Corp {
        void run() throws Exception;
    }

    private void scenariu(String nume, Corp corp) {
        System.out.println(nume);
        try {
            corp.run();
            reusite++;
            System.out.println("   [OK]\n");
        } catch (Throwable e) {
            esuate++;
            System.out.println("   [ESEC] " + e.getMessage() + "\n");
        }
    }

    private static void verifica(boolean conditie, String ce) {
        if (!conditie) throw new AssertionError(ce);
        System.out.println("   + " + ce);
    }

    private static void astepta(BooleanSupplier conditie, long ms, String ce) throws InterruptedException {
        long limita = System.currentTimeMillis() + ms;
        while (!conditie.getAsBoolean()) {
            if (System.currentTimeMillis() > limita) throw new AssertionError("nu s-a ajuns la: " + ce);
            Thread.sleep(50);
        }
        System.out.println("   + " + ce);
    }

    private static void respinge(Runnable r, String ce) {
        try {
            r.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            System.out.println("   + respins: " + ce + " (" + e.getMessage() + ")");
            return;
        }
        throw new AssertionError("trebuia respins: " + ce);
    }

    /** Cauta in jurnal un rand al sarcinii date cu evenimentul dat. */
    private boolean jurnalContine(int id, String eveniment) {
        String sarcina = "] #" + id + " ";
        return randuriJurnal.stream().anyMatch(r -> r.contains(sarcina) && r.contains("| " + eveniment));
    }
}
