package planificator;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.DefaultTableCellRenderer;

/**
 * Fereastra principala: tabelul sarcinilor, bara de butoane si panoul cu jurnalul.
 *
 * <p>Regula din lucrarea nr. 1 ramane: componentele Swing se modifica doar din firul Swing (EDT).
 * Planificatorul anunta schimbarile din firele lui, iar fereastra le muta pe EDT cu
 * {@link SwingUtilities#invokeLater}.</p>
 */
public final class FereastraPrincipala extends JFrame {
    private static final int MAX_CARACTERE_JURNAL = 200_000;

    private final Planificator planificator;
    private final DepozitSarcini depozit;
    private final ModelTabelSarcini model;
    private final JTable tabel;
    private final JTextArea jurnalText = new JTextArea();
    private final JLabel bara = new JLabel(" ");
    private final JButton pornesteAcum = new JButton("Porneste acum");
    private final JButton opreste = new JButton("Opreste");
    private final JButton sterge = new JButton("Sterge");
    private final JButton iesire = new JButton("Vezi iesirea");
    /** Evita sa punem in coada EDT zeci de reimprospatari cand multe sarcini se schimba deodata. */
    private volatile boolean reimprospatarePlanificata;

    public FereastraPrincipala(Planificator planificator, DepozitSarcini depozit) {
        super("Planificator de sarcini - Sisteme de operare");
        this.planificator = planificator;
        this.depozit = depozit;
        this.model = new ModelTabelSarcini(planificator);

        tabel = new JTable(model);
        tabel.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tabel.setRowHeight(24);
        tabel.setDefaultRenderer(Stare.class, new RandareStare());
        tabel.getSelectionModel().addListSelectionListener(e -> actualizeazaButoane());
        int[] latimi = {35, 160, 190, 150, 120, 50, 90, 80, 70, 260};
        for (int i = 0; i < latimi.length; i++) tabel.getColumnModel().getColumn(i).setPreferredWidth(latimi[i]);

        jurnalText.setEditable(false);
        jurnalText.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JScrollPane panouJurnal = new JScrollPane(jurnalText);
        panouJurnal.setPreferredSize(new Dimension(100, 240));
        panouJurnal.setBorder(BorderFactory.createTitledBorder("Jurnal (" + planificator.getJurnal().getFisier() + ")"));
        JScrollPane panouTabel = new JScrollPane(tabel);
        panouTabel.setPreferredSize(new Dimension(100, 340));
        JSplitPane impartire = new JSplitPane(JSplitPane.VERTICAL_SPLIT, panouTabel, panouJurnal);
        impartire.setResizeWeight(0.6);

        bara.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));

        JPanel continut = new JPanel(new BorderLayout());
        continut.add(creeazaBaraButoane(), BorderLayout.NORTH);
        continut.add(impartire, BorderLayout.CENTER);
        continut.add(bara, BorderLayout.SOUTH);
        setContentPane(continut);

        // Planificatorul si jurnalul vorbesc din firele lor; trecem pe EDT.
        planificator.adaugaAscultator(this::cereReimprospatare);
        planificator.getJurnal().adaugaAscultator(rand -> SwingUtilities.invokeLater(() -> adaugaInJurnal(rand)));

        // Coloana "Urmatoarea rulare" arata un numarator invers, asa ca reimprospatam o data pe secunda.
        new Timer(1000, e -> reimprospateaza()).start();

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                inchide();
            }
        });

        setPreferredSize(new Dimension(1250, 680));
        pack();
        setLocationRelativeTo(null);
        reimprospateaza();
    }

    private JToolBar creeazaBaraButoane() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        JButton adauga = new JButton("Adauga...");
        JButton exemple = new JButton("Incarca exemple");
        JButton salveaza = new JButton("Salveaza");

        adauga.addActionListener(e -> adauga());
        pornesteAcum.addActionListener(e -> cuSarcinaSelectata(s -> planificator.pornesteAcum(s.getId())));
        opreste.addActionListener(e -> cuSarcinaSelectata(s -> planificator.opreste(s.getId())));
        sterge.addActionListener(e -> cuSarcinaSelectata(this::stergeSarcina));
        iesire.addActionListener(e -> cuSarcinaSelectata(this::arataIesirea));
        exemple.addActionListener(e -> adaugaToate(Exemple.creeaza()));
        salveaza.addActionListener(e -> salveaza(true));

        tb.add(adauga);
        tb.add(pornesteAcum);
        tb.add(opreste);
        tb.add(sterge);
        tb.addSeparator();
        tb.add(iesire);
        tb.addSeparator();
        tb.add(exemple);
        tb.add(salveaza);
        return tb;
    }

    // ================================================================ actiuni

    private void adauga() {
        Sarcina s = DialogSarcina.arata(this, planificator.getSarcini());
        if (s == null) return;
        try {
            planificator.adauga(s);
            selecteaza(s.getId());
        } catch (RuntimeException ex) {
            eroare(ex);
        }
    }

    void adaugaToate(List<Sarcina> sarcini) {
        for (Sarcina s : sarcini) {
            try {
                planificator.adauga(s);
            } catch (RuntimeException ex) {
                planificator.getJurnal().info("Nu am putut adauga " + s + ": " + ex.getMessage());
            }
        }
    }

    private void stergeSarcina(Sarcina s) {
        int r = JOptionPane.showConfirmDialog(this, "Stergi sarcina " + s + "?", "Confirmare",
                JOptionPane.YES_NO_OPTION);
        if (r == JOptionPane.YES_OPTION) planificator.sterge(s.getId());
    }

    private void arataIesirea(Sarcina s) {
        RezultatExecutie r = s.getUltimulRezultat();
        if (r == null) {
            JOptionPane.showMessageDialog(this, "Sarcina nu a rulat inca.");
            return;
        }
        String text;
        if (r.fisierIesire() == null) {
            text = "Procesul nu a pornit: " + r.eroare();
        } else {
            try {
                byte[] octeti = Files.readAllBytes(r.fisierIesire());
                // cmd.exe scrie in codificarea consolei, nu in UTF-8.
                text = new String(octeti, codificareConsola());
                if (text.isBlank()) text = "(procesul nu a scris nimic)";
            } catch (IOException ex) {
                text = "Nu pot citi " + r.fisierIesire() + ": " + ex.getMessage();
            }
        }
        JTextArea zona = new JTextArea(text, 20, 80);
        zona.setEditable(false);
        zona.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JOptionPane.showMessageDialog(this, new JScrollPane(zona),
                "Iesirea ultimei rulari: " + s + (r.fisierIesire() == null ? "" : " - " + r.fisierIesire()),
                JOptionPane.PLAIN_MESSAGE);
    }

    private static Charset codificareConsola() {
        String nume = System.getProperty("stdout.encoding", System.getProperty("native.encoding"));
        try {
            return nume == null ? Charset.defaultCharset() : Charset.forName(nume);
        } catch (RuntimeException e) {
            return Charset.defaultCharset();
        }
    }

    private boolean salveaza(boolean anunta) {
        try {
            depozit.salveaza(planificator.getSarcini());
            planificator.getJurnal().info("Sarcinile au fost salvate in " + depozit.getFisier());
            if (anunta) JOptionPane.showMessageDialog(this, "Am salvat in " + depozit.getFisier().toAbsolutePath());
            return true;
        } catch (IOException ex) {
            eroare(ex);
            return false;
        }
    }

    private void inchide() {
        salveaza(false);
        setTitle(getTitle() + " - se inchide...");
        // Oprirea proceselor poate dura cateva secunde, asa ca nu o facem pe EDT.
        Thread t = new Thread(() -> {
            planificator.close();
            SwingUtilities.invokeLater(() -> {
                dispose();
                System.exit(0);
            });
        }, "inchidere");
        t.start();
    }

    // ================================================================ reimprospatare

    private void cereReimprospatare() {
        if (reimprospatarePlanificata) return;
        reimprospatarePlanificata = true;
        SwingUtilities.invokeLater(() -> {
            reimprospatarePlanificata = false;
            reimprospateaza();
        });
    }

    private void reimprospateaza() {
        Sarcina selectata = selectata();
        if (model.reimprospateaza() && selectata != null) selecteaza(selectata.getId());
        actualizeazaButoane();
        List<Sarcina> toate = planificator.getSarcini();
        long programate = toate.stream().filter(s -> s.getUrmatoareaRulare() != null).count();
        bara.setText("Sarcini: " + toate.size() + "   |   Programate: " + programate
                + "   |   In executie: " + planificator.numarInExecutie()
                + "   |   Fisier sarcini: " + depozit.getFisier().toAbsolutePath());
    }

    private void actualizeazaButoane() {
        boolean are = selectata() != null;
        pornesteAcum.setEnabled(are);
        opreste.setEnabled(are);
        sterge.setEnabled(are);
        iesire.setEnabled(are);
    }

    private void adaugaInJurnal(String rand) {
        jurnalText.append(rand + "\n");
        if (jurnalText.getDocument().getLength() > MAX_CARACTERE_JURNAL) {
            jurnalText.replaceRange("", 0, jurnalText.getDocument().getLength() - MAX_CARACTERE_JURNAL / 2);
        }
        jurnalText.setCaretPosition(jurnalText.getDocument().getLength());
    }

    // ================================================================ utilitare

    private Sarcina selectata() {
        int r = tabel.getSelectedRow();
        return r < 0 ? null : model.sarcinaDe(tabel.convertRowIndexToModel(r));
    }

    private void selecteaza(int id) {
        int r = model.randulSarcinii(id);
        if (r >= 0) tabel.setRowSelectionInterval(r, r);
    }

    private void cuSarcinaSelectata(java.util.function.Consumer<Sarcina> actiune) {
        Sarcina s = selectata();
        if (s == null) return;
        try {
            actiune.accept(s);
        } catch (RuntimeException ex) {
            eroare(ex);
        }
    }

    private void eroare(Exception ex) {
        JOptionPane.showMessageDialog(this, ex.getMessage(), "Eroare", JOptionPane.ERROR_MESSAGE);
    }

    /** Coloreaza celula "Stare", ca la indicatorul verde din TimerConditionat (Lab 1). */
    private static final class RandareStare extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object valoare, boolean selectat,
                                                       boolean focus, int rand, int col) {
            super.getTableCellRendererComponent(t, valoare, selectat, focus, rand, col);
            if (!selectat && valoare instanceof Stare s) {
                setBackground(switch (s) {
                    case PROGRAMATA -> new Color(0xE3EEFB);
                    case IN_EXECUTIE -> new Color(0xFFE8B0);
                    case FINALIZATA -> new Color(0xCDEFD3);
                    case ESUATA -> new Color(0xF8C9C4);
                    case OPRITA_TIMEOUT -> new Color(0xF1C6E7);
                    case ANULATA -> new Color(0xE2E2E2);
                });
                setForeground(Color.BLACK);
            }
            return this;
        }
    }
}
