package planificator;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Un set de sarcini de demonstratie, care acopera toate tipurile de declansare si toate starile.
 * Comenzile sunt inofensive (echo, ping pe adresa locala, listarea unui dosar).
 */
public final class Exemple {
    private Exemple() {
    }

    public static List<Sarcina> creeaza() {
        boolean w = ExecutorProces.WINDOWS;
        List<Sarcina> lista = new ArrayList<>();

        Sarcina salut = Sarcina.laInterval("Salut (interval)",
                w ? "echo Salut din planificator & ver" : "echo Salut din planificator && uname -a", 5, 10);
        lista.add(salut);

        lista.add(Sarcina.conditionata("Listare dupa #" + salut.getId(),
                w ? "dir /b" : "ls -1", salut.getId(), 10));

        lista.add(Sarcina.periodica("Ping periodic",
                w ? "ping -n 3 127.0.0.1" : "ping -c 3 127.0.0.1", 20, 10));

        lista.add(Sarcina.laInterval("Proces lung (timeout)",
                w ? "ping -n 60 127.0.0.1" : "sleep 60", 10, 5));

        lista.add(Sarcina.laInterval("Comanda cu eroare",
                w ? "dir C:\\nu-exista-acest-dosar" : "ls /nu-exista-acest-dosar", 15, 10));

        lista.add(Sarcina.laMomentFix("Mesaj la ora fixa",
                "echo Ora fixa a fost atinsa", LocalDateTime.now().plusMinutes(1).withNano(0), 10));
        return lista;
    }
}
