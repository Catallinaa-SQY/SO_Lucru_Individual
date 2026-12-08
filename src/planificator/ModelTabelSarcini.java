package planificator;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.table.AbstractTableModel;

/**
 * Modelul tabelului din fereastra principala. Se citeste doar din firul Swing (EDT):
 * lista de randuri este o copie facuta in {@link #reimprospateaza}.
 */
final class ModelTabelSarcini extends AbstractTableModel {
    private static final String[] COLOANE = {
            "#", "Nume", "Declansare", "Urmatoarea rulare", "Stare", "Rulari", "PID", "Cod iesire", "Durata", "Comanda"
    };
    static final int COL_STARE = 4;
    private static final DateTimeFormatter ORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Planificator planificator;
    private List<Sarcina> randuri = new ArrayList<>();

    ModelTabelSarcini(Planificator planificator) {
        this.planificator = planificator;
    }

    /**
     * Ia lista curenta de sarcini. Daca sarcinile sunt aceleasi, se actualizeaza doar celulele,
     * ca selectia utilizatorului sa nu se piarda; altfel se reconstruieste tot tabelul.
     *
     * @return true daca s-a schimbat structura (au aparut sau au disparut sarcini)
     */
    boolean reimprospateaza() {
        List<Sarcina> noi = planificator.getSarcini();
        boolean aceleasi = noi.size() == randuri.size();
        for (int i = 0; aceleasi && i < noi.size(); i++) {
            aceleasi = noi.get(i) == randuri.get(i);
        }
        randuri = noi;
        if (aceleasi) {
            if (!randuri.isEmpty()) fireTableRowsUpdated(0, randuri.size() - 1);
        } else {
            fireTableDataChanged();
        }
        return !aceleasi;
    }

    Sarcina sarcinaDe(int rand) {
        return rand >= 0 && rand < randuri.size() ? randuri.get(rand) : null;
    }

    int randulSarcinii(int id) {
        for (int i = 0; i < randuri.size(); i++) {
            if (randuri.get(i).getId() == id) return i;
        }
        return -1;
    }

    @Override
    public int getRowCount() {
        return randuri.size();
    }

    @Override
    public int getColumnCount() {
        return COLOANE.length;
    }

    @Override
    public String getColumnName(int c) {
        return COLOANE[c];
    }

    @Override
    public Class<?> getColumnClass(int c) {
        return switch (c) {
            case 0, 5 -> Integer.class;
            case COL_STARE -> Stare.class;
            default -> String.class;
        };
    }

    @Override
    public Object getValueAt(int rand, int col) {
        Sarcina s = randuri.get(rand);
        RezultatExecutie r = s.getUltimulRezultat();
        return switch (col) {
            case 0 -> s.getId();
            case 1 -> s.getNume();
            case 2 -> s.getTip() + ", " + s.descriereDeclansare();
            case 3 -> urmatoareaRulare(s.getUrmatoareaRulare());
            case COL_STARE -> s.getStare();
            case 5 -> s.getNumarRulari();
            case 6 -> {
                long pidActiv = planificator.pidActiv(s.getId());
                if (pidActiv > 0) yield pidActiv + " (activ)";
                yield r == null || r.pid() < 0 ? "" : String.valueOf(r.pid());
            }
            case 7 -> r == null ? "" : r.descriereCod();
            case 8 -> r == null ? "" : String.format("%.2f s", r.durataMs() / 1000.0);
            case 9 -> s.getComanda();
            default -> "";
        };
    }

    private static String urmatoareaRulare(LocalDateTime t) {
        if (t == null) return "-";
        long sec = Duration.between(LocalDateTime.now(), t).toSeconds();
        String cat;
        if (sec <= 0) cat = "acum";
        else if (sec < 60) cat = "in " + sec + " s";
        else if (sec < 3600) cat = "in " + sec / 60 + " min " + sec % 60 + " s";
        else cat = "in " + sec / 3600 + " h " + (sec % 3600) / 60 + " min";
        return cat + " (" + ORA.format(t) + ")";
    }
}
