# Planificator de sarcini

Lucrare individuala la disciplina "Sisteme de operare". Este un mini planificator de sarcini, asemanator cu Task Scheduler din Windows sau cu `cron` din Linux. Programul porneste procese reale la momentul potrivit, le urmareste (PID, durata, cod de iesire), le opreste daca depasesc limita de timp si scrie totul intr-un jurnal.

Lucrarea continua trei laboratoare:

| Laborator | Ce am preluat |
|---|---|
| Lab 1: timere in Java Swing | cele patru tipuri de declansare: interval, moment fix, periodic, conditionat |
| Lab 5: lansarea proceselor | `ProcessBuilder`, PID, asteptarea procesului, oprirea la expirarea timpului |
| Lab 7: Docker | imagine in doua etape si interfata grafica afisata in browser prin noVNC |

## Pornire

Ai nevoie de JDK 21 sau mai nou (proiectul a fost testat cu Temurin 25.0.3 pe Windows 11). Nu foloseste biblioteci externe.

```bat
compileaza.bat              :: compileaza si creeaza planificator.jar
porneste.bat                :: interfata grafica
porneste.bat --test         :: cele 10 scenarii de test
porneste.bat --consola      :: fara interfata, jurnalul apare in consola
```

Daca vrei fara scripturi:

```bat
javac --release 21 -encoding UTF-8 -d out src\planificator\*.java
java -cp out planificator.Main            :: --gui (implicit), --consola sau --test
```

Datele programului stau in dosarul `date\`, sau in dosarul dat de variabila de mediu `PLANIFICATOR_DATE`:

- `jurnal.log` contine toate evenimentele;
- `iesiri\sarcina-<id>-<moment>.txt` contine iesirea fiecarei rulari (stdout si stderr);
- `sarcini.properties` este lista sarcinilor, salvata la inchidere sau cu butonul "Salveaza".

## Cum se foloseste

1. **Adauga...**: completezi nume, comanda, tip de declansare, parametru si limita de timp. Comanda este rulata prin `cmd.exe /c` pe Windows si prin `sh -c` pe Linux, deci merg si `echo`, `dir`, `&&` sau `>`.
2. **Incarca exemple**: adauga sase sarcini demonstrative, care trec prin toate starile.
3. **Porneste acum**, **Opreste**, **Sterge**: actioneaza asupra sarcinii selectate.
4. **Vezi iesirea**: afiseaza ce a scris procesul la ultima rulare.

| Tip | Parametru | Comportament |
|---|---|---|
| Dupa interval | secunde | o singura rulare, dupa intarzierea data |
| La moment fix | `HH:mm`, `HH:mm:ss` sau `yyyy-MM-dd HH:mm` | o singura rulare, la ora data (maine, daca ora de azi a trecut) |
| Periodic | secunde | rulare repetata; daca rularea anterioara nu s-a terminat, cea noua este sarita |
| Conditionat | sarcina de care depinde | ruleaza de fiecare data cand acea sarcina se termina cu codul 0 |

Starile unei sarcini: Programata -> In executie -> Finalizata / Esuata / Oprita (timeout) / Anulata.

## Structura codului

```
src/planificator/
  TipDeclansare.java       cele 4 tipuri de declansare
  Stare.java               starile unei sarcini
  Sarcina.java             definitia si starea unei sarcini; metode de fabricare cu validare
  RezultatExecutie.java    PID, durata, cod de iesire, timeout, fisierul de iesire
  ExecutorProces.java      ProcessBuilder, waitFor cu limita, oprirea arborelui de procese
  Planificator.java        ScheduledExecutorService (ceasul) + pool de lucratori; dependente
  Jurnal.java              jurnal sincronizat (sectiune critica)
  DepozitSarcini.java      salvare si incarcare (.properties, UTF-8)
  Exemple.java             sarcinile demonstrative
  FereastraPrincipala.java interfata Swing (tabel, butoane, jurnal)
  ModelTabelSarcini.java   modelul tabelului
  DialogSarcina.java       formularul "Adauga sarcina"
  Main.java                modurile --gui, --consola si --test
  TestScenarii.java        10 scenarii de test cu procese reale
```

## Decizii de proiectare (de discutat in raport)

- **`ScheduledExecutorService` in loc de `java.util.Timer` (Lab 1).** `Timer` are un singur fir: o sarcina lenta le intarzie pe toate, iar o exceptie necapturata il opreste definitiv. Aici "ceasul" are doua fire si doar declanseaza sarcinile, iar procesele sunt asteptate de un pool separat de lucratori.
- **Evenimente in loc de interogare repetata.** `TimerConditionat` din Lab 1 verifica starea la fiecare 300 ms. Aici sarcina conditionata este pornita direct de evenimentul "dependenta s-a terminat cu cod 0", fara nicio interogare repetata.
- **`scheduleAtFixedRate`.** Ritmul ramane fix (t0+p, t0+2p, ...). O rulare care s-ar suprapune peste cea anterioara este sarita printr-un `compareAndSet` atomic, iar evenimentul apare in jurnal ca `SARITA`.
- **Oprirea arborelui de procese.** Procesul pornit este interpretorul (`cmd.exe` sau `sh`), iar comanda reala (`ping`) este copilul lui. La timeout se citeste intai lista descendentilor, apoi sunt opriti toti, intai cu `destroy()`, iar dupa 3 s cu `destroyForcibly()`. Altfel copilul ar ramane orfan.
- **Iesirea in fisier, nu prin pipe.** Un pipe pe care nu-l goleste nimeni se umple, iar procesul se blocheaza. Cu `redirectOutput(file)` sistemul de operare scrie direct in fisier.
- **Sincronizare.** `Jurnal` foloseste metode `synchronized`. Starea sarcinilor este `volatile`, iar colectiile sunt concurente (`ConcurrentSkipListMap`, `ConcurrentHashMap`, `CopyOnWriteArrayList`). Interfata este modificata doar prin `SwingUtilities.invokeLater`.

## Docker

Necesita Docker Desktop pornit.

```bat
docker build -t planificator:1.0 .
docker run --rm -p 6090:6080 -v planificator-date:/data planificator:1.0
```

Interfata se deschide in browser, la http://localhost:6090. Portul 6080 al calculatorului e folosit de containerul aplicatiei din Lab 7, de aceea aici se foloseste 6090. Modul fara interfata, cu jurnalul in consola (oprire cu `Ctrl+C` sau `docker stop`):

```bat
docker run --rm -e MOD=consola -v planificator-date:/data planificator:1.0
```

Detalii despre imagine:

- **Etapa de compilare** foloseste `eclipse-temurin:25-jdk-alpine`.
- **Imaginea finala** este `alpine:3.23` cu pachetul `openjdk25-jre`. Imaginile eclipse-temurin pentru Alpine sunt "headless": le lipseste `libawt_xawt.so`, iar Swing cade cu `HeadlessException`.
- Fusul orar implicit este `Europe/Chisinau`; se schimba cu `-e TZ=...`.
- In container comenzile ruleaza prin `sh -c` (Linux), deci sarcinile de exemplu folosesc `ls`, `sleep` si `ping -c`.
