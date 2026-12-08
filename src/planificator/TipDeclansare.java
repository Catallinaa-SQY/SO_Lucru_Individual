package planificator;

/**
 * Cele patru moduri de declanșare, preluate din timerele lucrării de laborator nr. 1.
 */
public enum TipDeclansare {
    /** O singură rulare, după un număr de secunde (TimerInterval din Lab 1). */
    INTERVAL("După interval"),
    /** O singură rulare, la o dată și o oră stabilite (TimerFixedTime din Lab 1). */
    MOMENT_FIX("La moment fix"),
    /** Rulare repetată, cu o perioadă fixă (TimerPeriodic din Lab 1). */
    PERIODIC("Periodic"),
    /** Rulare după terminarea cu succes a altei sarcini (TimerConditionat din Lab 1). */
    CONDITIONAT("Condiționat");

    private final String eticheta;

    TipDeclansare(String eticheta) {
        this.eticheta = eticheta;
    }

    @Override
    public String toString() {
        return eticheta;
    }
}
