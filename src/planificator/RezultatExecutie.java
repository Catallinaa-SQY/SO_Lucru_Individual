package planificator;

import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * Rezultatul unei rulări a unei sarcini.
 *
 * @param pid             identificatorul procesului dat de sistemul de operare (-1 dacă nu a pornit)
 * @param pornire         momentul pornirii
 * @param durataMs        cât a rulat procesul, în milisecunde
 * @param codIesire       codul de ieșire al procesului; null dacă procesul a fost oprit forțat sau nu a pornit
 * @param oprireLaTimeout true dacă procesul a depășit limita de timp și a fost oprit
 * @param fisierIesire    fișierul în care a fost scrisă ieșirea procesului (stdout și stderr)
 * @param eroare          mesajul de eroare, dacă procesul nu a putut fi pornit
 */
public record RezultatExecutie(long pid, LocalDateTime pornire, long durataMs, Integer codIesire,
                               boolean oprireLaTimeout, Path fisierIesire, String eroare) {

    /** Rezultatul unei sarcini al cărei proces nu a putut fi pornit (de exemplu, comanda nu există). */
    static RezultatExecutie esecLaPornire(LocalDateTime pornire, String eroare) {
        return new RezultatExecutie(-1, pornire, 0, null, false, null, eroare);
    }

    /** Sarcina s-a terminat singură, în limita de timp, cu codul 0. */
    public boolean succes() {
        return eroare == null && !oprireLaTimeout && codIesire != null && codIesire == 0;
    }

    /** Textul scurt afișat în coloana „Cod ieșire” a tabelului. */
    public String descriereCod() {
        if (eroare != null) return "nu a pornit";
        if (oprireLaTimeout) return "timeout";
        return codIesire == null ? "—" : String.valueOf(codIesire);
    }
}
