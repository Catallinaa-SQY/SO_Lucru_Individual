package planificator;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Inima aplicației: ține lista sarcinilor, le programează și le pornește procesele.
 *
 * <p>Sunt folosite două grupuri de fire:</p>
 * <ul>
 *   <li><b>ceasul</b> ({@link ScheduledExecutorService}) măsoară timpul și declanșează sarcinile.
 *       Firele lui nu așteaptă niciodată un proces, doar trimit munca mai departe, așa că o sarcină
 *       lentă nu poate întârzia declanșarea celorlalte;</li>
 *   <li><b>lucrătorii</b> (un pool cu număr variabil de fire) pornesc procesele și le așteaptă
 *       terminarea. Fiecare proces aflat în execuție ocupă un fir lucrător.</li>
 * </ul>
 *
 * <p>Spre deosebire de {@code java.util.Timer} din lucrarea nr. 1, care are un singur fir și se
 * oprește definitiv la prima excepție necapturată, executorul are mai multe fire și o excepție
 * afectează doar sarcina în care a apărut.</p>
 */
public final class Planificator implements AutoCloseable {
    private final ExecutorProces executor;
    private final Jurnal jurnal;

    private final ScheduledExecutorService ceas = Executors.newScheduledThreadPool(2, fabricaFire("ceas"));
    private final ExecutorService lucratori = Executors.newCachedThreadPool(fabricaFire("lucrator"));

    /** Sarcinile, ordonate după id. ConcurrentSkipListMap permite citiri și scrieri din fire diferite. */
    private final Map<Integer, Sarcina> sarcini = new ConcurrentSkipListMap<>();
    /** Programările active la ceas; anularea lor oprește declanșările viitoare. */
    private final Map<Integer, ScheduledFuture<?>> programari = new ConcurrentHashMap<>();
    /** Procesele aflate acum în execuție, după id-ul sarcinii. */
    private final Map<Integer, Process> active = new ConcurrentHashMap<>();
    /** Sarcinile oprite de utilizator în timpul rulării (rezultatul lor devine ANULATA, nu ESUATA). */
    private final Set<Integer> opriteManual = ConcurrentHashMap.newKeySet();
    private final List<Runnable> ascultatori = new CopyOnWriteArrayList<>();
    private volatile boolean inchis;

    public Planificator(ExecutorProces executor, Jurnal jurnal) {
        this.executor = executor;
        this.jurnal = jurnal;
    }

    /** Ascultătorul este anunțat după fiecare schimbare (sarcină nouă, stare nouă, ștergere). */
    public void adaugaAscultator(Runnable ascultator) {
        ascultatori.add(ascultator);
    }

    public Jurnal getJurnal() {
        return jurnal;
    }

    /** Copie a listei de sarcini, ordonată după id. */
    public List<Sarcina> getSarcini() {
        return new ArrayList<>(sarcini.values());
    }

    public Sarcina getSarcina(int id) {
        return sarcini.get(id);
    }

    /** PID-ul procesului care rulează acum pentru sarcina dată, sau -1. */
    public long pidActiv(int id) {
        Process p = active.get(id);
        return p == null ? -1 : p.pid();
    }

    public int numarInExecutie() {
        return active.size();
    }

    // ================================================================ operații publice

    public void adauga(Sarcina s) {
        if (inchis) throw new IllegalStateException("Planificatorul este închis.");
        if (s.getTip() == TipDeclansare.CONDITIONAT) {
            Integer dep = s.getDependentaId();
            if (!sarcini.containsKey(dep)) {
                throw new IllegalArgumentException("Sarcina #" + dep + ", de care depinde aceasta, nu există.");
            }
        }
        if (sarcini.putIfAbsent(s.getId(), s) != null) {
            throw new IllegalArgumentException("Există deja o sarcină cu id-ul #" + s.getId() + ".");
        }
        jurnal.eveniment(s, "ADAUGATA", s.getTip() + ", " + s.descriereDeclansare()
                + ", limită " + s.getLimitaSecunde() + " s, comanda: " + s.getComanda());
        programeaza(s);
        notifica();
    }

    /** Pornește sarcina imediat, indiferent de programare (butonul „Pornește acum”). */
    public void pornesteAcum(int id) {
        Sarcina s = cere(id);
        jurnal.eveniment(s, "MANUAL", "pornire cerută de utilizator");
        if (s.getTip() != TipDeclansare.PERIODIC) {
            // Pentru o sarcină care rulează o singură dată, pornirea manuală înlocuiește programarea.
            ScheduledFuture<?> f = programari.remove(id);
            if (f != null) f.cancel(false);
            s.setUrmatoareaRulare(null);
        }
        declanseaza(s, false);
    }

    /**
     * Anulează programarea sarcinii și, dacă procesul ei rulează, îl oprește.
     * Oprirea poate dura câteva secunde (vezi {@link ExecutorProces#opresteArbore}),
     * de aceea se face pe un fir lucrător și nu blochează interfața.
     */
    public void opreste(int id) {
        Sarcina s = cere(id);
        ScheduledFuture<?> f = programari.remove(id);
        if (f != null) f.cancel(false);
        s.setUrmatoareaRulare(null);

        Process p = active.get(id);
        if (p != null) {
            opriteManual.add(id);
            jurnal.eveniment(s, "OPRIRE", "opresc procesul pid=" + p.pid());
            lucratori.submit(() -> ExecutorProces.opresteArbore(p));
        } else {
            s.setStare(Stare.ANULATA);
            jurnal.eveniment(s, "ANULATA", "programarea a fost anulată");
        }
        notifica();
    }

    /** Șterge sarcina. Nu e permis dacă o altă sarcină depinde de ea. */
    public void sterge(int id) {
        Sarcina s = cere(id);
        for (Sarcina alta : sarcini.values()) {
            if (alta.getTip() == TipDeclansare.CONDITIONAT && alta.getDependentaId() == id) {
                throw new IllegalStateException("Nu pot șterge " + s + ": sarcina " + alta + " depinde de ea.");
            }
        }
        if (programari.containsKey(id) || active.containsKey(id)) opreste(id);
        sarcini.remove(id);
        jurnal.eveniment(s, "STEARSA", "");
        notifica();
    }

    @Override
    public void close() {
        if (inchis) return;
        inchis = true;
        programari.values().forEach(f -> f.cancel(false));
        programari.clear();
        ceas.shutdownNow();
        // Întreruperea face ca lucrătorii să iasă din waitFor și să-și oprească procesele.
        lucratori.shutdownNow();
        try {
            if (!lucratori.awaitTermination(10, TimeUnit.SECONDS)) {
                active.values().forEach(ExecutorProces::opresteArbore);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        jurnal.info("Planificatorul a fost oprit.");
    }

    // ================================================================ programare

    private void programeaza(Sarcina s) {
        switch (s.getTip()) {
            case INTERVAL -> programeazaOData(s, Duration.ofSeconds(s.getIntarziereSecunde()));
            case MOMENT_FIX -> {
                Duration pana = Duration.between(LocalDateTime.now(), s.getOraFixa());
                if (pana.isNegative()) {
                    s.setStare(Stare.ANULATA);
                    jurnal.eveniment(s, "EXPIRATA", "ora " + s.getOraFixa() + " a trecut deja");
                } else {
                    programeazaOData(s, pana);
                }
            }
            case PERIODIC -> {
                long p = s.getPerioadaSecunde();
                s.setUrmatoareaRulare(LocalDateTime.now().plusSeconds(p));
                // scheduleAtFixedRate păstrează ritmul: rulările sunt la t0+p, t0+2p, ... chiar dacă una
                // întârzie. Cu scheduleWithFixedDelay pauza s-ar măsura de la sfârșitul rulării anterioare,
                // iar ritmul ar „aluneca” în timp.
                programari.put(s.getId(), ceas.scheduleAtFixedRate(() -> declanseaza(s, true), p, p, TimeUnit.SECONDS));
            }
            case CONDITIONAT -> {
                // Nu verificăm periodic, ca TimerConditionat din Lab 1 (la 300 ms). Sarcina este pornită
                // de evenimentul „dependența s-a terminat cu succes”, în metoda executa().
                s.setUrmatoareaRulare(null);
                jurnal.eveniment(s, "ASTEAPTA", "pornește după succesul sarcinii #" + s.getDependentaId());
            }
        }
    }

    private void programeazaOData(Sarcina s, Duration intarziere) {
        s.setUrmatoareaRulare(LocalDateTime.now().plus(intarziere));
        programari.put(s.getId(), ceas.schedule(() -> declanseaza(s, true), intarziere.toMillis(), TimeUnit.MILLISECONDS));
    }

    /**
     * Rulează pe firul ceasului ({@code dinCeas}) sau pe firul care a cerut pornirea. Nu așteaptă procesul,
     * doar îl trimite unui lucrător, așa că firul ceasului se eliberează imediat.
     */
    private void declanseaza(Sarcina s, boolean dinCeas) {
        if (inchis) return;
        if (dinCeas) {
            if (s.getTip() == TipDeclansare.PERIODIC) {
                s.setUrmatoareaRulare(LocalDateTime.now().plusSeconds(s.getPerioadaSecunde()));
            } else {
                programari.remove(s.getId());
                s.setUrmatoareaRulare(null);
            }
        }
        if (!s.incearcaPornire()) {
            jurnal.eveniment(s, "SARITA", "rularea anterioară nu s-a terminat încă");
            notifica();
            return;
        }
        try {
            lucratori.submit(() -> executa(s));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            s.terminaRulare(); // planificatorul tocmai se închide
        }
    }

    /** Rulează pe un fir lucrător: pornește procesul, îl așteaptă, apoi stabilește starea. */
    private void executa(Sarcina s) {
        int id = s.getId();
        s.setStare(Stare.IN_EXECUTIE);
        notifica();

        RezultatExecutie r;
        try {
            r = executor.ruleaza(s, proces -> {
                active.put(id, proces);
                jurnal.eveniment(s, "PORNIT", "pid=" + proces.pid());
                notifica();
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            s.setStare(Stare.ANULATA);
            jurnal.eveniment(s, "INTRERUPT", "procesul a fost oprit la închiderea planificatorului");
            return;
        } catch (RuntimeException e) {
            r = RezultatExecutie.esecLaPornire(LocalDateTime.now(), e.toString());
        } finally {
            active.remove(id);
            s.terminaRulare();
        }

        s.setUltimulRezultat(r);
        s.marcheazaRulare();

        Stare noua;
        String eveniment;
        String detalii;
        if (opriteManual.remove(id)) {
            noua = Stare.ANULATA;
            eveniment = "OPRITA";
            detalii = "oprită de utilizator după " + r.durataMs() + " ms";
        } else if (r.eroare() != null) {
            noua = Stare.ESUATA;
            eveniment = "EROARE";
            detalii = "procesul nu a pornit: " + r.eroare();
        } else if (r.oprireLaTimeout()) {
            noua = Stare.OPRITA_TIMEOUT;
            eveniment = "TIMEOUT";
            detalii = "pid=" + r.pid() + " a depășit limita de " + s.getLimitaSecunde() + " s și a fost oprit";
        } else if (r.codIesire() == 0) {
            noua = Stare.FINALIZATA;
            eveniment = "TERMINAT";
            detalii = "pid=" + r.pid() + " cod=0 durata=" + r.durataMs() + " ms";
        } else {
            noua = Stare.ESUATA;
            eveniment = "ESUAT";
            detalii = "pid=" + r.pid() + " cod=" + r.codIesire() + " durata=" + r.durataMs() + " ms";
        }
        s.setStare(noua);
        jurnal.eveniment(s, eveniment, detalii);
        notifica();

        declanseazaDependente(s, r.succes());
    }

    /** Pornește sarcinile condiționate care așteaptă terminarea sarcinii date. */
    private void declanseazaDependente(Sarcina parinte, boolean succes) {
        for (Sarcina s : sarcini.values()) {
            if (s.getTip() != TipDeclansare.CONDITIONAT || s.getDependentaId() != parinte.getId()) continue;
            if (s.getStare() == Stare.ANULATA) continue;
            if (succes) {
                jurnal.eveniment(s, "CONDITIE", "sarcina #" + parinte.getId() + " s-a terminat cu succes");
                declanseaza(s, false);
            } else {
                jurnal.eveniment(s, "NEINDEPL", "sarcina #" + parinte.getId() + " nu s-a terminat cu succes, nu pornesc");
            }
        }
    }

    // ================================================================ utilitare

    private Sarcina cere(int id) {
        Sarcina s = sarcini.get(id);
        if (s == null) throw new IllegalArgumentException("Sarcina #" + id + " nu există.");
        return s;
    }

    private void notifica() {
        for (Runnable a : ascultatori) a.run();
    }

    /** Firele primesc nume clare (utile în jstack sau în managerul de activități) și sunt de tip daemon. */
    private static ThreadFactory fabricaFire(String prefix) {
        AtomicInteger n = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + n.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }
}
