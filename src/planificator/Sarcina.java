package planificator;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * O sarcina: ce comanda ruleaza, cand se declanseaza si cat timp are voie sa dureze.
 *
 * <p>Campurile care descriu sarcina sunt finale si nu se schimba dupa creare. Campurile de stare
 * sunt modificate de firele planificatorului si citite de firul Swing, de aceea sunt {@code volatile}
 * sau atomice: astfel orice fir vede imediat ultima valoare scrisa.</p>
 *
 * <p>Obiectele se creeaza prin metodele statice {@link #laInterval}, {@link #laMomentFix},
 * {@link #periodica} si {@link #conditionata}: fiecare primeste doar parametrii tipului sau.</p>
 */
public final class Sarcina {
    private static final AtomicInteger URMATORUL_ID = new AtomicInteger(1);
    private static final DateTimeFormatter FORMAT_ORA = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");

    // ---- definitia sarcinii (nu se schimba) ----
    private final int id;
    private final String nume;
    private final String comanda;
    private final TipDeclansare tip;
    private final long intarziereSecunde;
    private final LocalDateTime oraFixa;
    private final long perioadaSecunde;
    private final Integer dependentaId;
    private final long limitaSecunde;

    // ---- starea, modificata din mai multe fire ----
    private volatile Stare stare = Stare.PROGRAMATA;
    private volatile RezultatExecutie ultimulRezultat;
    private volatile LocalDateTime urmatoareaRulare;
    private final AtomicInteger numarRulari = new AtomicInteger();
    /** true cat timp procesul sarcinii ruleaza; impiedica doua rulari simultane ale aceleiasi sarcini. */
    private final AtomicBoolean ruleaza = new AtomicBoolean();

    private Sarcina(Integer id, String nume, String comanda, TipDeclansare tip, long intarziereSecunde,
                    LocalDateTime oraFixa, long perioadaSecunde, Integer dependentaId, long limitaSecunde) {
        if (nume == null || nume.isBlank()) {
            throw new IllegalArgumentException("Numele sarcinii nu poate fi gol.");
        }
        if (comanda == null || comanda.isBlank()) {
            throw new IllegalArgumentException("Comanda nu poate fi goala.");
        }
        if (tip == null) {
            throw new IllegalArgumentException("Lipseste tipul de declansare.");
        }
        if (limitaSecunde <= 0) {
            throw new IllegalArgumentException("Limita de timp trebuie sa fie mai mare decat 0 secunde.");
        }
        switch (tip) {
            case INTERVAL -> {
                if (intarziereSecunde < 0) {
                    throw new IllegalArgumentException("Intarzierea nu poate fi negativa.");
                }
            }
            case MOMENT_FIX -> {
                if (oraFixa == null) {
                    throw new IllegalArgumentException("Lipseste ora la care porneste sarcina.");
                }
            }
            case PERIODIC -> {
                if (perioadaSecunde <= 0) {
                    throw new IllegalArgumentException("Perioada trebuie sa fie mai mare decat 0 secunde.");
                }
            }
            case CONDITIONAT -> {
                if (dependentaId == null) {
                    throw new IllegalArgumentException("O sarcina conditionata trebuie sa depinda de alta sarcina.");
                }
            }
        }
        // Id-ul se genereaza abia dupa validare, ca o sarcina respinsa sa nu consume un numar.
        this.id = id != null ? id : URMATORUL_ID.getAndIncrement();
        this.nume = nume.trim();
        this.comanda = comanda.trim();
        this.tip = tip;
        this.intarziereSecunde = intarziereSecunde;
        this.oraFixa = oraFixa;
        this.perioadaSecunde = perioadaSecunde;
        this.dependentaId = dependentaId;
        this.limitaSecunde = limitaSecunde;
    }

    // ---------------------------------------------------------------- creare

    public static Sarcina laInterval(String nume, String comanda, long intarziereSecunde, long limitaSecunde) {
        return new Sarcina(null, nume, comanda, TipDeclansare.INTERVAL, intarziereSecunde, null, 0, null, limitaSecunde);
    }

    public static Sarcina laMomentFix(String nume, String comanda, LocalDateTime ora, long limitaSecunde) {
        return new Sarcina(null, nume, comanda, TipDeclansare.MOMENT_FIX, 0, ora, 0, null, limitaSecunde);
    }

    public static Sarcina periodica(String nume, String comanda, long perioadaSecunde, long limitaSecunde) {
        return new Sarcina(null, nume, comanda, TipDeclansare.PERIODIC, 0, null, perioadaSecunde, null, limitaSecunde);
    }

    public static Sarcina conditionata(String nume, String comanda, int dependentaId, long limitaSecunde) {
        return new Sarcina(null, nume, comanda, TipDeclansare.CONDITIONAT, 0, null, 0, dependentaId, limitaSecunde);
    }

    /**
     * Reface o sarcina citita din fisier, cu id-ul ei original. Contorul de id-uri este mutat
     * dupa acest id, ca sarcinile create ulterior sa nu primeasca un numar deja folosit.
     */
    static Sarcina refacere(int id, String nume, String comanda, TipDeclansare tip, long intarziereSecunde,
                            LocalDateTime oraFixa, long perioadaSecunde, Integer dependentaId, long limitaSecunde) {
        Sarcina s = new Sarcina(id, nume, comanda, tip, intarziereSecunde, oraFixa, perioadaSecunde,
                dependentaId, limitaSecunde);
        URMATORUL_ID.accumulateAndGet(id + 1, Math::max);
        return s;
    }

    // ---------------------------------------------------------------- definitie

    public int getId() { return id; }
    public String getNume() { return nume; }
    public String getComanda() { return comanda; }
    public TipDeclansare getTip() { return tip; }
    public long getIntarziereSecunde() { return intarziereSecunde; }
    public LocalDateTime getOraFixa() { return oraFixa; }
    public long getPerioadaSecunde() { return perioadaSecunde; }
    public Integer getDependentaId() { return dependentaId; }
    public long getLimitaSecunde() { return limitaSecunde; }

    /** Descrierea declansarii, afisata in tabel: "dupa 10 s", "la fiecare 5 s" etc. */
    public String descriereDeclansare() {
        return switch (tip) {
            case INTERVAL -> "dupa " + intarziereSecunde + " s";
            case MOMENT_FIX -> "la " + FORMAT_ORA.format(oraFixa);
            case PERIODIC -> "la fiecare " + perioadaSecunde + " s";
            case CONDITIONAT -> "dupa succesul #" + dependentaId;
        };
    }

    // ---------------------------------------------------------------- stare

    public Stare getStare() { return stare; }
    public RezultatExecutie getUltimulRezultat() { return ultimulRezultat; }
    public LocalDateTime getUrmatoareaRulare() { return urmatoareaRulare; }
    public int getNumarRulari() { return numarRulari.get(); }
    public boolean ruleazaAcum() { return ruleaza.get(); }

    void setStare(Stare stare) { this.stare = stare; }
    void setUltimulRezultat(RezultatExecutie rezultat) { this.ultimulRezultat = rezultat; }
    void setUrmatoareaRulare(LocalDateTime moment) { this.urmatoareaRulare = moment; }
    void marcheazaRulare() { numarRulari.incrementAndGet(); }

    /**
     * Incearca sa marcheze sarcina ca pornita. Operatia compareAndSet este atomica: daca doua fire
     * o apeleaza in acelasi timp, doar unul primeste true. Asa o sarcina periodica lenta nu ajunge
     * sa ruleze in doua exemplare.
     */
    boolean incearcaPornire() { return ruleaza.compareAndSet(false, true); }

    void terminaRulare() { ruleaza.set(false); }

    @Override
    public String toString() {
        return "#" + id + " " + nume;
    }
}
