package planificator;

/**
 * Cele patru moduri de declansare, preluate din timerele lucrarii de laborator nr. 1.
 */
public enum TipDeclansare {
    /** O singura rulare, dupa un numar de secunde (TimerInterval din Lab 1). */
    INTERVAL("Dupa interval"),
    /** O singura rulare, la o data si o ora stabilite (TimerFixedTime din Lab 1). */
    MOMENT_FIX("La moment fix"),
    /** Rulare repetata, cu o perioada fixa (TimerPeriodic din Lab 1). */
    PERIODIC("Periodic"),
    /** Rulare dupa terminarea cu succes a altei sarcini (TimerConditionat din Lab 1). */
    CONDITIONAT("Conditionat");

    private final String eticheta;

    TipDeclansare(String eticheta) {
        this.eticheta = eticheta;
    }

    @Override
    public String toString() {
        return eticheta;
    }
}
