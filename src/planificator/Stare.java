package planificator;

/**
 * Starile prin care trece o sarcina. Seamana cu starile unui proces din sistemul de operare:
 * pregatit (PROGRAMATA), in executie (IN_EXECUTIE) si terminat (celelalte stari).
 */
public enum Stare {
    PROGRAMATA("Programata"),
    IN_EXECUTIE("In executie"),
    FINALIZATA("Finalizata"),
    ESUATA("Esuata"),
    OPRITA_TIMEOUT("Oprita (timeout)"),
    ANULATA("Anulata");

    private final String eticheta;

    Stare(String eticheta) {
        this.eticheta = eticheta;
    }

    @Override
    public String toString() {
        return eticheta;
    }
}
