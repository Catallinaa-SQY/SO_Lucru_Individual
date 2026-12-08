package planificator;

import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * Rezultatul unei rulari a unei sarcini.
 *
 * @param pid             identificatorul procesului dat de sistemul de operare (-1 daca nu a pornit)
 * @param pornire         momentul pornirii
 * @param durataMs        cat a rulat procesul, in milisecunde
 * @param codIesire       codul de iesire al procesului; null daca procesul a fost oprit fortat sau nu a pornit
 * @param oprireLaTimeout true daca procesul a depasit limita de timp si a fost oprit
 * @param fisierIesire    fisierul in care a fost scrisa iesirea procesului (stdout si stderr)
 * @param eroare          mesajul de eroare, daca procesul nu a putut fi pornit
 */
public record RezultatExecutie(long pid, LocalDateTime pornire, long durataMs, Integer codIesire,
                               boolean oprireLaTimeout, Path fisierIesire, String eroare) {

    /** Rezultatul unei sarcini al carei proces nu a putut fi pornit (de exemplu, comanda nu exista). */
    static RezultatExecutie esecLaPornire(LocalDateTime pornire, String eroare) {
        return new RezultatExecutie(-1, pornire, 0, null, false, null, eroare);
    }

    /** Sarcina s-a terminat singura, in limita de timp, cu codul 0. */
    public boolean succes() {
        return eroare == null && !oprireLaTimeout && codIesire != null && codIesire == 0;
    }

    /** Textul scurt afisat in coloana "Cod iesire" a tabelului. */
    public String descriereCod() {
        if (eroare != null) return "nu a pornit";
        if (oprireLaTimeout) return "timeout";
        return codIesire == null ? "-" : String.valueOf(codIesire);
    }
}
