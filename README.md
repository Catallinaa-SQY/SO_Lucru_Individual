# Planificator de sarcini

Lucrare individuală la disciplina „Sisteme de operare”. Este un mini planificator de sarcini, asemănător cu Task Scheduler din Windows sau cu `cron` din Linux. Programul pornește procese reale la momentul potrivit, le urmărește (PID, durată, cod de ieșire), le oprește dacă depășesc limita de timp și scrie totul într-un jurnal.

Lucrarea continuă trei laboratoare:

| Laborator | Ce am preluat |
|---|---|
| Lab 1: timere în Java Swing | cele patru tipuri de declanșare: interval, moment fix, periodic, condiționat |
| Lab 5: lansarea proceselor | `ProcessBuilder`, PID, așteptarea procesului, oprirea la expirarea timpului |
| Lab 7: Docker | imagine în două etape și interfața grafică afișată în browser prin noVNC |

## Pornire

Ai nevoie de JDK 21 sau mai nou (proiectul a fost testat cu Temurin 25.0.3 pe Windows 11). Nu folosește biblioteci externe.

```bat
compileaza.bat              :: compilează și creează planificator.jar
porneste.bat                :: interfața grafică
porneste.bat --test         :: cele 10 scenarii de test
porneste.bat --consola      :: fără interfață, jurnalul apare în consolă
```

Dacă vrei fără scripturi:

```bat
javac -encoding UTF-8 -d out src\planificator\*.java
java -cp out planificator.Main            :: --gui (implicit), --consola sau --test
```

Datele programului stau în dosarul `date\`, sau în dosarul dat de variabila de mediu `PLANIFICATOR_DATE`:

- `jurnal.log` conține toate evenimentele;
- `iesiri\sarcina-<id>-<moment>.txt` conține ieșirea fiecărei rulări (stdout și stderr);
- `sarcini.properties` este lista sarcinilor, salvată la închidere sau cu butonul „Salvează”.

## Cum se folosește

1. **Adaugă…**: completezi nume, comandă, tip de declanșare, parametru și limită de timp. Comanda este rulată prin `cmd.exe /c` pe Windows și prin `sh -c` pe Linux, deci merg și `echo`, `dir`, `&&` sau `>`.
2. **Încarcă exemple**: adaugă șase sarcini demonstrative, care trec prin toate stările.
3. **Pornește acum**, **Oprește**, **Șterge**: acționează asupra sarcinii selectate.
4. **Vezi ieșirea**: afișează ce a scris procesul la ultima rulare.

| Tip | Parametru | Comportament |
|---|---|---|
| După interval | secunde | o singură rulare, după întârzierea dată |
| La moment fix | `HH:mm`, `HH:mm:ss` sau `yyyy-MM-dd HH:mm` | o singură rulare, la ora dată (mâine, dacă ora de azi a trecut) |
| Periodic | secunde | rulare repetată; dacă rularea anterioară nu s-a terminat, cea nouă este sărită |
| Condiționat | sarcina de care depinde | rulează de fiecare dată când acea sarcină se termină cu codul 0 |

Stările unei sarcini: Programată → În execuție → Finalizată / Eșuată / Oprită (timeout) / Anulată.

## Structura codului

```
src/planificator/
  TipDeclansare.java       cele 4 tipuri de declanșare
  Stare.java               stările unei sarcini
  Sarcina.java             definiția și starea unei sarcini; metode de fabricare cu validare
  RezultatExecutie.java    PID, durată, cod de ieșire, timeout, fișierul de ieșire
  ExecutorProces.java      ProcessBuilder, waitFor cu limită, oprirea arborelui de procese
  Planificator.java        ScheduledExecutorService (ceasul) + pool de lucrători; dependențe
  Jurnal.java              jurnal sincronizat (secțiune critică)
  DepozitSarcini.java      salvare și încărcare (.properties, UTF-8)
  Exemple.java             sarcinile demonstrative
  FereastraPrincipala.java interfața Swing (tabel, butoane, jurnal)
  ModelTabelSarcini.java   modelul tabelului
  DialogSarcina.java       formularul „Adaugă sarcină”
  Main.java                modurile --gui, --consola și --test
  TestScenarii.java        10 scenarii de test cu procese reale
```

## Decizii de proiectare (de discutat în raport)

- **`ScheduledExecutorService` în loc de `java.util.Timer` (Lab 1).** `Timer` are un singur fir: o sarcină lentă le întârzie pe toate, iar o excepție necapturată îl oprește definitiv. Aici „ceasul” are două fire și doar declanșează sarcinile, iar procesele sunt așteptate de un pool separat de lucrători.
- **Evenimente în loc de interogare repetată.** `TimerConditionat` din Lab 1 verifica starea la fiecare 300 ms. Aici sarcina condiționată este pornită direct de evenimentul „dependența s-a terminat cu cod 0”, fără nicio interogare repetată.
- **`scheduleAtFixedRate`.** Ritmul rămâne fix (t₀+p, t₀+2p, …). O rulare care s-ar suprapune peste cea anterioară este sărită printr-un `compareAndSet` atomic, iar evenimentul apare în jurnal ca `SARITA`.
- **Oprirea arborelui de procese.** Procesul pornit este interpretorul (`cmd.exe` sau `sh`), iar comanda reală (`ping`) este copilul lui. La timeout se citește întâi lista descendenților, apoi sunt opriți toți, întâi cu `destroy()`, iar după 3 s cu `destroyForcibly()`. Altfel copilul ar rămâne orfan.
- **Ieșirea în fișier, nu prin pipe.** Un pipe pe care nu-l golește nimeni se umple, iar procesul se blochează. Cu `redirectOutput(file)` sistemul de operare scrie direct în fișier.
- **Sincronizare.** `Jurnal` folosește metode `synchronized`. Starea sarcinilor este `volatile`, iar colecțiile sunt concurente (`ConcurrentSkipListMap`, `ConcurrentHashMap`, `CopyOnWriteArrayList`). Interfața este modificată doar prin `SwingUtilities.invokeLater`.

## Docker

Necesită Docker Desktop pornit.

```bat
docker build -t planificator:1.0 .
docker run --rm -p 6080:6080 -v planificator-date:/data planificator:1.0
```

Interfața se deschide în browser, la http://localhost:6080. Modul fără interfață:

```bat
docker run --rm -e MOD=consola -v planificator-date:/data planificator:1.0
```

În container comenzile rulează prin `sh -c` (Linux), deci sarcinile de exemplu folosesc `ls`, `sleep` și `ping -c`.
