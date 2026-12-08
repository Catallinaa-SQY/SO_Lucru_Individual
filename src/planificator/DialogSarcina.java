package planificator;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

/** Fereastra "Adauga sarcina". Valideaza datele si intoarce sarcina creata, sau null la anulare. */
final class DialogSarcina extends JDialog {
    private static final DateTimeFormatter DATA_ORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]");

    private final JTextField nume = new JTextField(28);
    private final JTextField comanda = new JTextField(28);
    private final JComboBox<TipDeclansare> tip = new JComboBox<>(TipDeclansare.values());
    private final JLabel eticheta = new JLabel();
    private final JTextField parametru = new JTextField(12);
    private final JComboBox<Sarcina> dependenta;
    private final JSpinner limita = new JSpinner(new SpinnerNumberModel(30, 1, 86_400, 1));
    private final JLabel ajutor = new JLabel(" ");
    private Sarcina rezultat;

    private DialogSarcina(JFrame parinte, List<Sarcina> existente) {
        super(parinte, "Adauga sarcina", true);
        dependenta = new JComboBox<>(existente.toArray(new Sarcina[0]));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 4, 12));
        int r = 0;
        rand(form, r++, "Nume:", nume);
        rand(form, r++, "Comanda:", comanda);
        rand(form, r++, "Declansare:", tip);
        rand(form, r++, eticheta, parametru);
        rand(form, r++, new JLabel("Depinde de:"), dependenta);
        rand(form, r++, "Limita de timp (s):", limita);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = r;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(8, 4, 4, 4);
        form.add(ajutor, c);

        comanda.setToolTipText(ExecutorProces.WINDOWS
                ? "Rulata prin cmd.exe /c, de ex.: ping -n 3 127.0.0.1"
                : "Rulata prin sh -c, de ex.: ping -c 3 127.0.0.1");

        JButton ok = new JButton("Adauga");
        JButton anuleaza = new JButton("Anuleaza");
        ok.addActionListener(e -> confirma());
        anuleaza.addActionListener(e -> dispose());
        JPanel butoane = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        butoane.add(ok);
        butoane.add(anuleaza);

        tip.addActionListener(e -> actualizeazaCampuri());
        actualizeazaCampuri();

        getContentPane().add(form, BorderLayout.CENTER);
        getContentPane().add(butoane, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(ok);
        pack();
        setResizable(false);
        setLocationRelativeTo(parinte);
    }

    /** Deschide dialogul si intoarce sarcina creata, sau null daca utilizatorul a anulat. */
    static Sarcina arata(JFrame parinte, List<Sarcina> existente) {
        DialogSarcina d = new DialogSarcina(parinte, existente);
        d.setVisible(true); // modal: blocheaza pana la inchidere
        return d.rezultat;
    }

    private void actualizeazaCampuri() {
        TipDeclansare t = (TipDeclansare) tip.getSelectedItem();
        boolean conditionat = t == TipDeclansare.CONDITIONAT;
        parametru.setEnabled(!conditionat);
        dependenta.setEnabled(conditionat);
        switch (t) {
            case INTERVAL -> {
                eticheta.setText("Intarziere (s):");
                parametru.setText("10");
                ajutor.setText("Ruleaza o singura data, dupa numarul de secunde dat.");
            }
            case MOMENT_FIX -> {
                eticheta.setText("Ora (HH:mm[:ss]):");
                parametru.setText(LocalTime.now().plusMinutes(1).withSecond(0).withNano(0).toString());
                ajutor.setText("Azi la ora data (maine, daca a trecut). Merge si '2026-12-24 18:00'.");
            }
            case PERIODIC -> {
                eticheta.setText("Perioada (s):");
                parametru.setText("30");
                ajutor.setText("Ruleaza repetat; daca rularea anterioara nu s-a terminat, cea noua e sarita.");
            }
            case CONDITIONAT -> {
                eticheta.setText("Parametru:");
                parametru.setText("");
                ajutor.setText(dependenta.getItemCount() == 0
                        ? "Adauga intai sarcina de care depinde aceasta."
                        : "Ruleaza de fiecare data cand sarcina aleasa se termina cu cod 0.");
            }
        }
    }

    private void confirma() {
        try {
            TipDeclansare t = (TipDeclansare) tip.getSelectedItem();
            long lim = ((Number) limita.getValue()).longValue();
            String n = nume.getText();
            String cmd = comanda.getText();
            rezultat = switch (t) {
                case INTERVAL -> Sarcina.laInterval(n, cmd, numar(parametru.getText(), "Intarzierea"), lim);
                case MOMENT_FIX -> Sarcina.laMomentFix(n, cmd, citesteOra(parametru.getText()), lim);
                case PERIODIC -> Sarcina.periodica(n, cmd, numar(parametru.getText(), "Perioada"), lim);
                case CONDITIONAT -> {
                    Sarcina dep = (Sarcina) dependenta.getSelectedItem();
                    if (dep == null) throw new IllegalArgumentException("Alege sarcina de care depinde aceasta.");
                    yield Sarcina.conditionata(n, cmd, dep.getId(), lim);
                }
            };
            dispose();
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(this, e.getMessage(), "Date incorecte", JOptionPane.WARNING_MESSAGE);
        }
    }

    private static long numar(String text, String camp) {
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(camp + " trebuie sa fie un numar intreg de secunde.");
        }
    }

    /** Accepta "HH:mm", "HH:mm:ss" sau "yyyy-MM-dd HH:mm[:ss]". */
    static LocalDateTime citesteOra(String text) {
        String t = text.trim();
        try {
            LocalDateTime dt = LocalDateTime.parse(t, DATA_ORA);
            if (!dt.isAfter(LocalDateTime.now())) {
                throw new IllegalArgumentException("Data si ora alese au trecut deja.");
            }
            return dt;
        } catch (DateTimeParseException ignorat) {
            // nu e data completa, incercam doar ora
        }
        try {
            LocalDateTime dt = LocalDate.now().atTime(LocalTime.parse(t));
            return dt.isAfter(LocalDateTime.now()) ? dt : dt.plusDays(1);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Ora trebuie scrisa ca HH:mm, HH:mm:ss sau yyyy-MM-dd HH:mm.");
        }
    }

    private static void rand(JPanel p, int y, String text, JComponent camp) {
        rand(p, y, new JLabel(text), camp);
    }

    private static void rand(JPanel p, int y, JLabel eticheta, JComponent camp) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = y;
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        p.add(eticheta, c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        p.add(camp, c);
    }
}
