# MESA Field Assistant — Android MVP 0.2.0

Assistente offline per giuntisti fibra ottica, con menu laterale in stile Telegram. Android nativo Java, nessun framework web. Il repository è pubblico: non caricare sinottici reali, foto di rete, credenziali, backup o dati dei clienti.

## Apertura
Android Studio: File → Open, scegliere la cartella radice del repository. JDK 17, Android SDK 35, Gradle 8.9, AGP 8.7.3. Se non è disponibile il wrapper, utilizzare Gradle 8.9 installato localmente e generare il wrapper con `gradle wrapper --gradle-version 8.9`. Compilazione: `gradle :app:testDebugUnitTest :app:assembleDebug`. APK debug: app/build/outputs/apk/debug/app-debug.apk.

## Regola iniziale FiberCop
Profilo CREATION 23/11/2026: rosso, verde, giallo, marrone, blu, viola, nero, rosa, arancione, turchese, bianco, grigio. 12 pieni, 12 con tacca singola, 12 con doppia tacca. Il nero nelle serie marcate è trasparente marcato. Tubetti oltre il dodicesimo sono numerati senza attribuzione cromatica non verificata. Cartelle ARLO: 8 posizioni, due quartine; assegnazione in ordine di inserimento, da verificare sul campo. La precedente indicazione Marostica (153 = blu con anelli) non coincide con questo profilo (153 = arancione): non usare per lavori reali sul cavo specifico prima di verifica fisica/documentale. Nessuna certificazione ufficiale FiberCop. Non usare l'app come unica fonte per tagliare fibre attive.

## Sessione
Cavo alimentazione N-, totale FO, numero tubetti e capienza. Aggiungere cavi di uscita, poi associazioni singole o sequenziali. Il totale è cumulativo, una FO sorgente e una FO per destinazione non possono essere riutilizzate nella stessa sessione. Stato previsto/eseguito. Sinottico virtuale a stella derivato dalla sessione, non editor GIS. Cantieri, chiusure, note, documenti locali PDF/immagini. Archivio atomico JSON privato. Backup ZIP con allegati via selettore Android; Google Drive se il provider è disponibile. Ripristino sostituisce i dati locali dopo conferma. Limite 25 MB per allegato, 100 MB per backup.

## Google
L'app contiene l'integrazione Credential Manager; è necessaria la configurazione OAuth reale prima di poter accedere. In Google Cloud creare client Android per it.mesa.fieldassistant con SHA-1 del certificato di firma e client web nello stesso progetto; passare il client web come proprietà Gradle MESA_GOOGLE_CLIENT_ID (es. in ~/.gradle/gradle.properties). Non serve un client secret nel codice. L'accesso identifica un profilo locale, non implementa verifica server né isolamento multiutente. In assenza di configurazione è possibile lavorare offline. Il backup Drive usa il selettore Android, non sincronizzazione automatica Drive API. Non pubblicare dati di lavoro.

## Roadmap
Verifica profili cavo con foto, editor grafico di sinottici con nodi e tratte, GIS, import PDF con collegamenti agli elementi, checklist chiusure e report, misure OTDR, listino e contabilità, eventuale Drive API e autenticazione server. Questa è una prima base, non un prodotto collaudato sul campo.

## 0.2 — elementi, IN/OUT e foto GPS
Scheda elemento stabile nel cantiere (ROE/PTE/PTA/ARLO/GL/muffola/PFS/armadio/pozzetto/POP); collegamento sessioni esistenti, nuovi cavi IN/OUT con quartine e riferimento elemento. GPS Map Camera delega lo scatto alla fotocamera Android tramite FileProvider, acquisisce la posizione dopo lo scatto (permesso facoltativo), salva una JPEG timbrata nell'archivio privato e include coordinate/precisione nei dati del backup. La mappa viene aperta esplicitamente tramite un'app esterna; nessun servizio cartografico contattato automaticamente e nessuna mini-mappa reale impressa nella foto. Immagine ridimensionata a massimo circa 2560 px; originale temporaneo rimosso dopo il salvataggio. Verificare precisione e tempi prima di usare la foto come prova documentale.
