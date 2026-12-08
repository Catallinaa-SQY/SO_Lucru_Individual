package planificator;

/**
 * Stările prin care trece o sarcină. Seamănă cu stările unui proces din sistemul de operare:
 * pregătit (PROGRAMATA), în execuție (IN_EXECUTIE) și terminat (celelalte stări).
 */
public enum Stare {
    PROGRAMATA("Programată"),
    IN_EXECUTIE("În execuție"),
    FINALIZATA("Finalizată"),
    ESUATA("Eșuată"),
    OPRITA_TIMEOUT("Oprită (timeout)"),
    ANULATA("Anulată");

    private final String eticheta;

    Stare(String eticheta) {
        this.eticheta = eticheta;
    }

    @Override
    public String toString() {
        return eticheta;
    }
}
